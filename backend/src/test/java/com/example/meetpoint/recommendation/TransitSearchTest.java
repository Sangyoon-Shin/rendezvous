package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.graph.BusNetwork;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 버스와 지하철을 섞은 예상 경로 (D-110). 역 S0..S7 은 한 노선 위에 1.5km · 3분 간격이다. */
class TransitSearchTest {

    /** 역에서 북쪽으로 4.4km 떨어진 동네: 걸어서 갈 역이 없다. */
    private static final double FAR = Fixtures.LAT + 0.04;

    private static StationData city(BusNetwork bus) {
        StationData c = Fixtures.city(Collections.nCopies(8, Fixtures.metrics(300, 20, 10, 10, 2, 10)));
        return new StationData(c.graph(), c.areas(), c.region(), c.dataAsOf(), c.analysisVersion(), c.profiles(), bus);
    }

    private static double lon(int station) {
        return Fixtures.LON0 + station * Fixtures.STEP_LON;
    }

    private static BusNetwork.Route bus(String name, double wait, int[] stops, int... tenths) {
        return new BusNetwork.Route(name, wait, stops, tenths);
    }

    /** 0: 먼 동네, 1: S0 앞, 2: S5 앞 */
    private static final List<BusNetwork.Stop> STOPS = List.of(new BusNetwork.Stop("먼동네", FAR, lon(0)),
            new BusNetwork.Stop("에스영앞", Fixtures.LAT, lon(0)), new BusNetwork.Stop("에스오앞", Fixtures.LAT, lon(5)));

    private static GraphRoutes.Route route(StationData city, double lat, double lon, String to) {
        return GraphRoutes.route(city, Origins.resolve("가영", lat, lon, city), city.area(to));
    }

    @Test
    void 바로_가는_버스가_빠르면_버스로_간다() {
        StationData city = city(new BusNetwork(STOPS, List.of(bus("146", 4, new int[] {0, 2}, 0, 120))));
        GraphRoutes.Route r = route(city, FAR, lon(0), "S5");

        assertThat(r.minutes()).isEqualTo(16);   // 대기 4 + 탑승 12
        assertThat(r.transfers()).isZero();
        assertThat(r.legs()).singleElement().satisfies(l -> {
            assertThat(l.mode()).isEqualTo(Mode.BUS);
            assertThat(l.lineNames()).containsExactly("146");
            assertThat(l.boardingStop()).isEqualTo("먼동네");
            assertThat(l.alightingStop()).isEqualTo("에스오앞");
            assertThat(l.durationSeconds()).isEqualTo(720);
        });
    }

    @Test
    void 버스에서_지하철로_갈아탄다() {
        StationData city = city(new BusNetwork(STOPS, List.of(bus("7", 5, new int[] {0, 1}, 0, 100))));
        GraphRoutes.Route r = route(city, FAR, lon(0), "S4");

        assertThat(r.minutes()).isEqualTo(30);   // 버스 5 + 10, 지하철 3 + 12
        assertThat(r.transfers()).isEqualTo(1);
        assertThat(r.legs()).extracting(RouteLeg::mode).containsExactly(Mode.BUS, Mode.SUBWAY);
        assertThat(r.legs().get(1).boardingStop()).isEqualTo("역0");
    }

    @Test
    void 버스에서_버스로_갈아탄다() {
        List<BusNetwork.Stop> stops = new ArrayList<>(STOPS);
        stops.add(new BusNetwork.Stop("건너편", Fixtures.LAT + 0.001, lon(0)));   // 1번에서 걸어서 약 2분
        StationData city = city(new BusNetwork(stops, List.of(bus("7", 2, new int[] {0, 1}, 0, 50),
                bus("급행", 2, new int[] {3, 2}, 0, 40))));
        GraphRoutes.Route r = route(city, FAR, lon(0), "S5");

        assertThat(r.minutes()).isEqualTo(15);   // 2 + 5, 걷기 1.9, 2 + 4
        assertThat(r.transfers()).isEqualTo(1);
        assertThat(r.legs()).extracting(RouteLeg::mode).containsExactly(Mode.BUS, Mode.WALKING, Mode.BUS);
    }

    @Test
    void 거꾸로는_타지_않고_지하철이_빠르면_지하철로_간다() {
        StationData city = city(new BusNetwork(STOPS, List.of(bus("146", 4, new int[] {2, 1}, 0, 10),
                bus("느림", 5, new int[] {1, 2}, 0, 900))));
        GraphRoutes.Route r = route(city, Fixtures.LAT, lon(0), "S5");
        assertThat(r.minutes()).isEqualTo(18);
        assertThat(r.legs()).extracting(RouteLeg::mode).containsExactly(Mode.SUBWAY);
    }

    @Test
    void 환승_제한을_지킬_수_있으면_조금_느려도_지킨다() {
        StationData city = city(new BusNetwork(STOPS, List.of(bus("7", 1, new int[] {0, 1}, 0, 30),
                bus("직행", 5, new int[] {0, 2}, 0, 200))));
        Origins.Origin from = Origins.resolve("가영", FAR, lon(0), city);
        TransitSearch search = TransitSearch.from(city, from.lat(), from.lng());

        assertThat(GraphRoutes.route(city, from, city.area("S5"), search, null).minutes()).isEqualTo(22);
        GraphRoutes.Route direct = GraphRoutes.route(city, from, city.area("S5"), search, 0);
        assertThat(direct.minutes()).isEqualTo(25);
        assertThat(direct.transfers()).isZero();
        // 지킬 수 없으면 가장 빠른 경로를 보이고 제한을 넘었다고 판정하게 둔다
        assertThat(GraphRoutes.route(city, from, city.area("S4"), search, 0).transfers()).isEqualTo(1);
    }

    @Test
    void 버스로_닿지_못하면_역까지_거리로_어림한다() {
        BusNetwork elsewhere = new BusNetwork(List.of(new BusNetwork.Stop("딴곳", 37.2, 127.5),
                new BusNetwork.Stop("딴곳2", 37.21, 127.5)), List.of(bus("1", 5, new int[] {0, 1}, 0, 30)));
        assertThat(route(city(elsewhere), FAR, lon(0), "S5")).isEqualTo(route(city(BusNetwork.EMPTY), FAR, lon(0), "S5"));
    }

    /** 남에게는 처음 도보를 빼고 보이므로, 출발 좌표는 처음 도보에만 있어야 한다 (D-59). */
    @Test
    void 출발_좌표는_처음_도보에만_들어간다() {
        StationData city = city(new BusNetwork(STOPS, List.of(bus("7", 5, new int[] {0, 1}, 0, 100))));
        double lat = FAR + 0.003;
        GraphRoutes.Route r = route(city, lat, lon(0), "S4");
        assertThat(r.legs().get(0).mode()).isEqualTo(Mode.WALKING);
        assertThat(r.legs().get(0).points().get(0).lat()).isEqualTo(lat);
        assertThat(r.legs().subList(1, r.legs().size())).flatExtracting(RouteLeg::points).noneMatch(p -> p.lat() == lat);
    }

    @Test
    void 추천_카드의_시간과_기록에_남는_추정이_같고_버스_안내를_한다() {
        StationData city = city(new BusNetwork(STOPS, List.of(bus("146", 4, new int[] {0, 2}, 0, 120))));
        List<RecommendationProgress.CandidateOutcome> saved = new ArrayList<>();
        RecommendationProgress progress = new RecommendationProgress() {
            @Override
            public void candidates(List<RecommendationProgress.CandidateOutcome> outcomes) {
                saved.addAll(outcomes);
            }
        };
        var props = new RecommendationProperties("서울", "kakao", 40, 50, 5);
        var request = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(new Participant("가", "S0", 60, null, null), new Participant("나", "S7", 60, null, null)));
        RecommendationResult r = new PrototypeRecommendationService(null, null, Fixtures.places(), props)
                .recommend(request, city, null, false, progress);
        assertThat(r.recommendations()).isNotEmpty().allSatisfy(c -> {
            double[] est = saved.stream().filter(o -> o.stationGroupId().equals(c.candidateAreaId())).findFirst()
                    .orElseThrow().estimatedMinutes();
            for (int i = 0; i < est.length; i++) {
                assertThat(est[i]).isEqualTo(c.participants().get(i).durationMinutes());
            }
        });
        assertThat(r.warnings()).filteredOn(w -> w.code().equals("TRAVEL_ESTIMATED")).singleElement()
                .satisfies(w -> assertThat(w.message()).contains("지하철과 버스 노선으로 계산한 예상 시간"));
        assertThat(r.warnings()).noneMatch(w -> w.code().equals("ORIGIN_BUS_ESTIMATE"));
    }
}
