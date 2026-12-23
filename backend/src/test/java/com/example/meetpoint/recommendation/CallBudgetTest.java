package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.kakao.KakaoProperties;
import com.example.meetpoint.common.kakao.KakaoQuota;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.KakaoTransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.client.TransitRouteClient.Status;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** 작업당 호출 예산·재시도·일일 한도 (명세서 16.3, 2단계 완료 기준 "예산 초과 0건"). */
class CallBudgetTest {

    private final RecommendationProperties props = new RecommendationProperties("서울", "kakao", 40, 50, 5);

    private static StationData city() {
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            m.add(Fixtures.metrics(300 + i * 10, 15, 12, 10, 4, 15));
        }
        return Fixtures.city(m);
    }

    private static PrototypeRecommendationRequest request(int people) {
        List<Participant> ps = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            ps.add(new Participant("p" + i, "S" + (i % 8), 90, null, null));
        }
        return new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL, ps);
    }

    private RecommendationResult run(int people, TransitRouteClient client) {
        return new PrototypeRecommendationService(null, null, Fixtures.places(), props)
                .recommend(request(people), city(), client);
    }

    @Test
    void transientFailureIsRetriedOnce() {
        Map<String, AtomicInteger> attempts = new ConcurrentHashMap<>();
        TransitRouteClient flaky = (fLat, fLon, tLat, tLon) -> {
            int n = attempts.computeIfAbsent(fLon + "," + tLon, k -> new AtomicInteger()).incrementAndGet();
            return n == 1 ? RouteResult.fail(Status.API_UNAVAILABLE, "503") : RouteResult.ok(20, 0, 0);
        };
        RecommendationResult r = run(2, flaky);
        assertThat(r.recommendations()).isNotEmpty();
        assertThat(r.warnings()).noneMatch(w -> w.code().equals("API_UNAVAILABLE"));
        assertThat(attempts.values()).allSatisfy(a -> assertThat(a.get()).isEqualTo(2));
        assertThat(r.usage().routeCalls()).isEqualTo(attempts.values().stream().mapToInt(AtomicInteger::get).sum());
    }

    @Test
    void persistentOutageNeverExceedsJobBudget_andIsNotBlamedOnOrigin() {
        AtomicInteger calls = new AtomicInteger();
        TransitRouteClient down = (fLat, fLon, tLat, tLon) -> {
            calls.incrementAndGet();
            return RouteResult.fail(Status.API_UNAVAILABLE, "503");
        };
        RecommendationResult r = run(5, down);   // 5명 × 8곳 = 첫 조회 40, 재시도 여유 10
        assertThat(calls.get()).isLessThanOrEqualTo(props.jobCallBudget());
        assertThat(r.usage().routeCalls()).isEqualTo(calls.get());
        assertThat(r.status()).isEqualTo("FAILED");
        assertThat(r.warnings()).anyMatch(w -> w.code().equals("API_UNAVAILABLE"));
        assertThat(r.warnings()).noneMatch(w -> w.message().contains("출발지를 확인"));
        assertThat(r.noCandidateWithinLimits().message()).contains("응답하지 않아");
    }

    private static void assertAllEstimated(RecommendationResult r) {
        assertThat(r.status()).isEqualTo("DONE");
        assertThat(r.recommendations()).isNotEmpty().allSatisfy(c -> assertThat(c.travel().estimated()).isTrue());
        assertThat(r.usage().transitProvider()).isEqualTo("estimate");
        assertThat(r.warnings()).noneMatch(w -> w.code().equals("QUOTA_EXCEEDED"));
        assertThat(r.warnings()).filteredOn(w -> w.code().equals("TRAVEL_ESTIMATED")).singleElement()
                .satisfies(w -> assertThat(w.message()).contains("지하철 기준 예상 시간").doesNotContain("TRANSIT_PROVIDER"));
    }

    /** D-109: 도중에 한도가 차면 받은 실제 시간(1분)도 쓰지 않고 모두 추정으로 바꾼다. */
    @Test
    void quotaRunningOutMidJobSwitchesEveryRouteToEstimates() {
        AtomicInteger calls = new AtomicInteger();
        TransitRouteClient spent = (fLat, fLon, tLat, tLon) -> calls.incrementAndGet() <= 3
                ? RouteResult.ok(1, 0, 0) : RouteResult.fail(Status.QUOTA_EXCEEDED, "한도");
        RecommendationResult r = run(2, spent);
        assertAllEstimated(r);
        assertThat(r.usage().routeCalls()).isEqualTo(calls.get());
        RecommendationResult estimateOnly = run(2, null);
        assertThat(r.recommendations()).usingRecursiveComparison().isEqualTo(estimateOnly.recommendations());
    }

    /** 중간 역이 그래프로 이어지지 않으면 0분으로 꾸미지 않고 실패로 둔다. */
    @Test
    void midpointWithoutGraphPathFailsInsteadOfShowingZeroMinutes() {
        StationData base = city();
        List<SubwayGraph.Hub> hubs = base.areas().keySet().stream()
                .map(id -> new SubwayGraph.Hub("L1:" + id, "L1", "1호선", id, id)).toList();
        StationData cut = new StationData(new SubwayGraph(hubs, List.of(), "cut"), base.areas(), base.region(),
                base.dataAsOf(), base.analysisVersion());
        PrototypeRecommendationRequest far = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(new Participant("가", "S0", 90, null, null), new Participant("나", "S7", 90, null, null)));
        RecommendationResult r = new PrototypeRecommendationService(null, null, Fixtures.places(), props)
                .recommend(far, cut, (a, b, c, d) -> RouteResult.fail(Status.QUOTA_EXCEEDED, "한도"), true);
        assertThat(r.status()).isEqualTo("FAILED");
        assertThat(r.recommendations()).isEmpty();
    }

    private static KakaoQuota quota(int routeFree, int localFree) {
        return new KakaoQuota(null, new KakaoProperties("k", null, 0, routeFree, localFree, 0.9),
                Clock.fixed(Instant.parse("2026-11-19T03:00:00Z"), ZoneId.of("Asia/Seoul")));
    }

    /** D-109: 남은 경로 한도가 모자라면 카카오를 한 번도 부르지 않고 추정으로 추천한다. */
    @Test
    void jobUsesEstimatesWhenRemainingDailyRouteQuotaIsTooSmall() {
        KakaoQuota quota = quota(50, 100);   // 경로 한도 45
        StationDataRepository stations = mock(StationDataRepository.class);
        when(stations.get()).thenReturn(city());
        KakaoTransitRouteClient kakao = mock(KakaoTransitRouteClient.class);
        when(kakao.configured()).thenReturn(true);
        PrototypeRecommendationService service =
                new PrototypeRecommendationService(stations, kakao, Fixtures.places(), props, quota);
        assertThat(service.routeQuotaLeft(5)).isTrue();   // 5명 → 최대 40회, 45 남음
        assertThat(quota.tryAcquire(KakaoQuota.Api.ROUTE, 10)).isTrue();   // 35 남음
        assertThat(service.routeQuotaLeft(5)).isFalse();
        assertThat(service.routeQuotaLeft(2)).isTrue();   // 2명 → 최대 24회

        assertThat(service.preflight(request(5))).hasSize(5);
        RecommendationResult r = service.recommend(request(5), false, RecommendationProgress.NONE);
        assertAllEstimated(r);
        assertThat(r.usage().routeCalls()).isZero();
        verify(kakao, never()).routes(anyDouble(), anyDouble(), anyDouble(), anyDouble());
    }

    @Test
    void jobDoesNotStartWhenPlaceSearchQuotaIsTooSmall() {
        PrototypeRecommendationService service =
                new PrototypeRecommendationService(null, null, Fixtures.places(), props, quota(50, 20));
        assertThatThrownBy(service::checkPlaceQuota).isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.QUOTA_EXCEEDED));
    }
}
