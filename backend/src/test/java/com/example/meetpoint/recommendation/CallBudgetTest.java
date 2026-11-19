package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.kakao.KakaoProperties;
import com.example.meetpoint.common.kakao.KakaoQuota;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.client.TransitRouteClient.Status;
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

    @Test
    void quotaRunningOutMidJobIsExplained() {
        TransitRouteClient spent = (fLat, fLon, tLat, tLon) -> RouteResult.fail(Status.QUOTA_EXCEEDED, "한도");
        RecommendationResult r = run(2, spent);
        assertThat(r.status()).isEqualTo("FAILED");
        assertThat(r.warnings()).anyMatch(w -> w.code().equals("QUOTA_EXCEEDED"));
        assertThat(r.noCandidateWithinLimits().message()).contains("내일");
    }

    @Test
    void jobDoesNotStartWhenRemainingDailyQuotaIsTooSmall() {
        KakaoQuota quota = new KakaoQuota(null, new KakaoProperties("k", null, 0, 50, 100, 0.9),
                Clock.fixed(Instant.parse("2026-11-19T03:00:00Z"), ZoneId.of("Asia/Seoul")));   // 경로 한도 45
        PrototypeRecommendationService service =
                new PrototypeRecommendationService(null, null, Fixtures.places(), props, quota);
        service.checkDailyQuota(5);   // 5명 → 최대 40회, 45 남음: 통과
        assertThat(quota.tryAcquire(KakaoQuota.Api.ROUTE, 10)).isTrue();   // 35 남음
        assertThatThrownBy(() -> service.checkDailyQuota(5))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.QUOTA_EXCEEDED);
                    assertThat(e.getMessage()).contains("35회");
                });
        service.checkDailyQuota(2);   // 2명 → 최대 16회: 통과
    }
}
