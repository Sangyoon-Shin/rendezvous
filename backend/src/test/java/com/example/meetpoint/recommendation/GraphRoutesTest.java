package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 우리 노선 데이터로 그리는 경로: 지나는 역 순서, 환승에서 끊김, 출발 좌표가 새지 않음. */
class GraphRoutesTest {

    private final StationData city = Fixtures.city(Collections.nCopies(6, null));

    @Test
    void 지나는_역을_차례로_잇는다() {
        StationArea s0 = city.area("S0");
        GraphRoutes.Route r = GraphRoutes.route(city, Origins.resolve("가영", s0.lat(), s0.lon(), city), city.area("S4"));

        assertThat(r.transfers()).isZero();
        assertThat(r.minutes()).isEqualTo((int) Math.round(RecommendationRules.WAIT_MINUTES + 12));
        RouteLeg ride = r.legs().stream().filter(l -> l.mode() == Mode.SUBWAY).findFirst().orElseThrow();
        assertThat(ride.points()).hasSize(5);
        assertThat(ride.lineNames()).containsExactly("1호선");
        assertThat(ride.points().get(4).lng()).isEqualTo(city.area("S4").lon());
    }

    @Test
    void 갈아타면_노선마다_구간이_나뉜다() {
        SubwayGraph g = new SubwayGraph(List.of(new SubwayGraph.Hub("A:1", "A", "1호선", "가", "G1"),
                new SubwayGraph.Hub("A:2", "A", "1호선", "나", "G2"), new SubwayGraph.Hub("B:2", "B", "2호선", "나", "G2"),
                new SubwayGraph.Hub("B:3", "B", "2호선", "다", "G3")),
                List.of(new SubwayGraph.EdgeRow("A:1", "A:2", 3, false), new SubwayGraph.EdgeRow("A:2", "B:2", 4, true),
                        new SubwayGraph.EdgeRow("B:2", "B:3", 5, false)), "t");
        SubwayGraph.Path p = g.path("G1", "G3");
        assertThat(p.minutes()).isEqualTo(12);
        assertThat(p.transfers()).isEqualTo(1);
        assertThat(p.rides()).extracting(SubwayGraph.Ride::lineName).containsExactly("1호선", "2호선");
        assertThat(p.rides().get(1).groupIds()).containsExactly("G2", "G3");
        assertThat(g.path("G3", "G1")).isNull();
    }

    @Test
    void 환승역은_타고_내리는_노선의_자리를_쓰고_선은_끊기지_않는다() {
        StationArea a = city.area("S0");
        StationArea b = city.area("S2");
        StationArea c = city.area("S4");
        SubwayGraph g = new SubwayGraph(List.of(
                new SubwayGraph.Hub("A:0", "A", "1호선", "가", "S0", a.lat(), a.lon()),
                new SubwayGraph.Hub("A:2", "A", "1호선", "나", "S2", b.lat() + 0.001, b.lon()),
                new SubwayGraph.Hub("B:2", "B", "2호선", "나", "S2", b.lat() - 0.001, b.lon()),
                new SubwayGraph.Hub("B:4", "B", "2호선", "다", "S4", c.lat() - 0.002, c.lon())),
                List.of(new SubwayGraph.EdgeRow("A:0", "A:2", 3, false), new SubwayGraph.EdgeRow("A:2", "B:2", 1, true),
                        new SubwayGraph.EdgeRow("B:2", "B:4", 3, false)), "t");
        StationData data = new StationData(g, java.util.Map.of("S0", a, "S2", b, "S4", c), "서울", "2026-09", "test");

        List<RouteLeg> rides = GraphRoutes.route(data, Origins.resolve("가영", a.lat(), a.lon(), data), c).legs().stream()
                .filter(l -> l.mode() == Mode.SUBWAY).toList();
        assertThat(rides).hasSize(2);
        assertThat(rides.get(0).points().get(1).lat()).isEqualTo(b.lat() + 0.001);
        assertThat(rides.get(1).points()).hasSize(3);
        assertThat(rides.get(1).points().get(0)).isEqualTo(rides.get(0).points().get(1));
        assertThat(rides.get(1).points().get(2).lat()).isEqualTo(c.lat() - 0.002);
    }

    @Test
    void 역이_멀어_버스로_가면_출발_좌표를_넣지_않는다() {
        double lat = Fixtures.LAT + 0.03;   // 역에서 약 3.3km
        GraphRoutes.Route r = GraphRoutes.route(city, Origins.resolve("나영", lat, Fixtures.LON0, city), city.area("S5"));
        assertThat(r.legs().get(0).mode()).isEqualTo(Mode.BUS);
        assertThat(r.legs()).flatExtracting(RouteLeg::points).noneMatch(p -> Math.abs(p.lat() - lat) < 1e-6);
    }
}
