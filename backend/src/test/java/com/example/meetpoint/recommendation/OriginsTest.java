package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Origin;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RoutePoint;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** 실제 출발 장소 처리 (명세서 3.4, 4.3, 8.1, 10.5, D-25). */
class OriginsTest {

    /** 역 사이 1.5km. 역 S1 에서 동쪽으로 dx 미터 떨어진 출발 좌표. */
    private static Origin near(int station, double dxMeters) {
        double lon = Fixtures.LON0 + station * Fixtures.STEP_LON + dxMeters / 1500 * Fixtures.STEP_LON;
        return new Origin("집", Fixtures.LAT, lon);
    }

    private static StationData city() {
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            m.add(Fixtures.metrics(200 + i * 50, 15, 12, 10, 4, 15));
        }
        return Fixtures.city(m);
    }

    private static Participant person(String name, Origin o, int limit, Integer maxWalk) {
        return new Participant(name, o, null, limit, null, maxWalk);
    }

    @Test
    void accessStationsAreThoseWithinFifteenMinutesWalk() {
        // S2 에서 동쪽 600m: S2 까지 약 10.4분, S3 까지 900m 약 15.6분 → S2 만
        Origins.Origin o = Origins.resolve(person("가", near(2, 600), 60, null), city());
        assertThat(o.access()).extracting(a -> a.station().id()).containsExactly("S2");
        assertThat(o.access().get(0).minutes()).isBetween(10.0, 11.0);
        assertThat(o.access().get(0).mode()).isEqualTo(Origins.AccessMode.WALK);
        assertThat(o.busAccess()).isFalse();
        assertThat(o.near()).isEqualTo("역2역 근처");
        // 역 한가운데(750m)는 양쪽 다 13분 → 두 역 모두
        Origins.Origin mid = Origins.resolve(person("나", near(2, 750), 60, null), city());
        assertThat(mid.access()).extracting(a -> a.station().id()).containsExactlyInAnyOrder("S2", "S3");
    }

    @Test
    void farFromAnyStationStillGetsNearestStation_butOutsideRegionIsRejected() {
        Origins.Origin far = Origins.resolve(person("가", new Origin("외곽", Fixtures.LAT + 0.015, Fixtures.LON0), 60,
                null), city());   // 북쪽 약 1.7km
        // 걸어서 15분 안에 역이 없다 → 버스 근사 (명세서 8.3): 1.7km × 1.4 ÷ 300m/분 + 8분 ≈ 15.9분 (걸으면 약 29분)
        assertThat(far.busAccess()).isTrue();
        assertThat(far.access().get(0).mode()).isEqualTo(Origins.AccessMode.BUS);
        assertThat(far.access().get(0).minutes()).isBetween(15.5, 16.5);
        assertThat(far.access()).hasSizeBetween(1, 3);
        assertThatThrownBy(() -> Origins.resolve(person("나", new Origin("먼 곳", Fixtures.LAT + 0.2, Fixtures.LON0), 60,
                null), city())).isInstanceOf(BusinessException.class).hasMessageContaining("테스트 범위");
    }

    @Test
    void busFormulaAndChoiceBetweenWalkingAndBus() {
        assertThat(Origins.busMinutes(3000)).isEqualTo(3000 * 1.4 / 300 + 8);   // 22분
        assertThat(Origins.walkMinutes(3000)).isEqualTo(3000 * 1.3 / 75);       // 52분
        // 버스 근사는 대기 8분이 있어 짧은 거리에서는 걷기가 빠르다 (약 520m 이하)
        assertThat(Origins.busMinutes(400)).isGreaterThan(Origins.walkMinutes(400));
    }

    @Test
    void busAccessShortensEstimatesForFarOrigins() {
        // 북쪽 2km 떨어진 출발지: 걸어서 역까지 약 35분, 버스면 약 17분 → 추정이 줄어 축소 후보에 들어가기 쉬워진다
        Origin north = new Origin("외곽", Fixtures.LAT + 0.018, Fixtures.LON0 + 3 * Fixtures.STEP_LON);
        Origins.Origin o = Origins.resolve(person("가", north, 60, null), city());
        assertThat(o.busAccess()).isTrue();
        PrototypeRecommendationService service = new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "estimate", 40, 4));
        RecommendationResult r = service.recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(person("가", north, 30, null), person("나", near(3, 0), 30, null))), city(), null);
        assertThat(r.warnings()).anyMatch(w -> w.code().equals("ORIGIN_BUS_ESTIMATE") && w.message().contains("가님"));
        // 버스 근사가 없었다면(걸어서 35분) 30분 제한 안의 후보가 없었을 것
        assertThat(r.recommendations()).isNotEmpty();
        assertThat(r.recommendations().get(0).participants().get(0).durationMinutes()).isLessThanOrEqualTo(30);
    }

    @Test
    void walkAddsEstimatedFirstAndLastWalkToTransferWalk() {
        StationData data = city();
        Origins.Origin o = Origins.resolve(person("가", near(0, 300), 60, null), data);
        StationArea dest = data.area("S4");
        RoutePoint board = new RoutePoint(Fixtures.LAT, Fixtures.LON0);                  // S0 에서 승차 (300m)
        RoutePoint alight = new RoutePoint(Fixtures.LAT, dest.lon());                     // S4 에서 하차 (0m)
        RouteResult r = new RouteResult(TransitRouteClient.Status.OK, 30, 1, 3, null, List.of(
                new RouteLeg(Mode.SUBWAY, 600, List.of(board, new RoutePoint(Fixtures.LAT, Fixtures.LON0 + 0.01))),
                new RouteLeg(Mode.WALKING, 180, List.of()),
                new RouteLeg(Mode.SUBWAY, 900, List.of(new RoutePoint(Fixtures.LAT, Fixtures.LON0 + 0.02), alight))));
        Origins.Walk w = Origins.walk(o, dest, r, false);
        assertThat(w.quality()).isEqualTo(Origins.WalkQuality.ESTIMATED);
        assertThat(w.minutes()).isEqualTo(3 + 5);   // 환승 3분 + 처음 300m 약 5.2분 + 마지막 0분

        RouteResult noPoints = new RouteResult(TransitRouteClient.Status.OK, 30, 1, 3, null,
                List.of(new RouteLeg(Mode.SUBWAY, 600, List.of())));
        assertThat(Origins.walk(o, dest, noPoints, false).quality()).isEqualTo(Origins.WalkQuality.MISSING);
    }

    @Test
    void walkLimitFollowsSpecTable() {
        Origins.Walk est = new Origins.Walk(16, Origins.WalkQuality.ESTIMATED);
        assertThat(Origins.judge(est, 16)).isEqualTo(Origins.WalkVerdict.PASS);
        assertThat(Origins.judge(est, 15)).isEqualTo(Origins.WalkVerdict.PASS_NEAR_LIMIT);
        assertThat(Origins.judge(est, 14)).isEqualTo(Origins.WalkVerdict.PASS_NEAR_LIMIT);
        assertThat(Origins.judge(est, 13)).isEqualTo(Origins.WalkVerdict.FAIL);
        assertThat(Origins.judge(new Origins.Walk(16, Origins.WalkQuality.MEASURED), 15))
                .isEqualTo(Origins.WalkVerdict.FAIL);   // 실측에는 여유 없음
        assertThat(Origins.judge(new Origins.Walk(null, Origins.WalkQuality.MISSING), 10))
                .isEqualTo(Origins.WalkVerdict.PASS_UNKNOWN);
        assertThat(Origins.judge(est, null)).isEqualTo(Origins.WalkVerdict.PASS);
    }

    @Test
    void kakaoIsCalledFromRealOriginAndNoCoordinatesComeBack() {
        List<double[]> calls = new CopyOnWriteArrayList<>();
        TransitRouteClient client = (fromLat, fromLon, toLat, toLon) -> {
            calls.add(new double[] {fromLat, fromLon});
            return RouteResult.ok(25, 0, 0);
        };
        Origin home = near(0, 500);
        PrototypeRecommendationService service = new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "kakao", 40, 4));
        RecommendationResult r = service.recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(person("가", home, 60, null), person("나", near(7, -200), 60, null))), city(), client);
        assertThat(calls).anySatisfy(c -> {
            assertThat(c[0]).isEqualTo(home.lat());
            assertThat(c[1]).isEqualTo(home.lng());
        });
        assertThat(r.recommendations()).isNotEmpty();
        assertThat(r.recommendations().get(0).participants()).extracting(RecommendationResult.ParticipantTravel::originNear)
                .containsExactly("역0역 근처", "역7역 근처");
        String json = r.toString();
        assertThat(json).doesNotContain(String.valueOf(home.lng()));
    }

    @Test
    void routeNotFoundNearbyBecomesWalk_andWalkNearLimitWarns() {
        // 나 는 S3 에서 동쪽 700m (약 12분). S3 로 가는 카카오 경로 없음 → 도보 약 12분
        TransitRouteClient client = (fromLat, fromLon, toLat, toLon) ->
                Fixtures.index(toLon) == 3 && fromLon > toLon
                        ? RouteResult.fail(TransitRouteClient.Status.ROUTE_NOT_FOUND, "없음")
                        : RouteResult.ok(20, 0, 0);
        PrototypeRecommendationService service = new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "kakao", 40, 4));
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            m.add(Fixtures.metrics(i == 3 ? 900 : 60, 15, 12, 10, 4, 15));   // S3 가 목적에 가장 맞음
        }
        RecommendationResult r = service.recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(person("가", near(1, 0), 60, null), person("나", near(3, 700), 60, 11))), Fixtures.city(m),
                client);
        RecommendationResult.Card s3 = r.recommendations().stream()
                .filter(c -> c.candidateAreaId().equals("S3")).findFirst().orElseThrow();
        RecommendationResult.ParticipantTravel na = s3.participants().get(1);
        assertThat(na.durationMinutes()).isEqualTo(12);
        assertThat(na.walkingEstimated()).isTrue();
        assertThat(na.walkNote()).contains("가까울 수 있어요");   // 12분 > 11분, 여유 2분 안
        assertThat(r.warnings()).noneMatch(w -> "S3".equals(w.candidateAreaId()));
    }

    @Test
    void midpointUsesRealOriginsAndReportsDistance() {
        PrototypeRecommendationService service = new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "kakao", 40, 4));
        // 가운데는 S3 와 S4 사이 600m 지점(S3 쪽) → S3, 거리 약 600m
        RecommendationResult r = service.recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                        List.of(person("가", near(0, 0), 90, null), person("나", near(7, -300), 90, null))), city(),
                Fixtures.routes(4, Map.of(), Map.of()), true);
        assertThat(r.midpoint().stationId()).isEqualTo("S3");
        assertThat(r.midpoint().distanceMeters()).isBetween(550, 650);
    }
}
