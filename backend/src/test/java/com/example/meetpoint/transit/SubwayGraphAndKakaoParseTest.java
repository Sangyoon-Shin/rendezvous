package com.example.meetpoint.transit;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.location.KakaoPlaceSearchClient;
import com.example.meetpoint.purpose.Subpurpose.Visit;
import com.example.meetpoint.transit.client.KakaoTransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SubwayGraphAndKakaoParseTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void multiSourceDijkstraStartsFromEveryLineOfOriginStation() {
        // A 역은 1호선·2호선 환승역. 2호선으로 가면 C 까지 4분, 1호선으로 B 경유하면 10분
        List<SubwayGraph.Hub> hubs = List.of(
                new SubwayGraph.Hub("L1:A", "L1", "1호선", "A", "GA"),
                new SubwayGraph.Hub("L2:A", "L2", "2호선", "A", "GA"),
                new SubwayGraph.Hub("L1:B", "L1", "1호선", "B", "GB"),
                new SubwayGraph.Hub("L1:C", "L1", "1호선", "C", "GC"),
                new SubwayGraph.Hub("L2:C", "L2", "2호선", "C", "GC"));
        List<SubwayGraph.EdgeRow> edges = List.of(
                new SubwayGraph.EdgeRow("L1:A", "L1:B", 5, false),
                new SubwayGraph.EdgeRow("L1:B", "L1:C", 5, false),
                new SubwayGraph.EdgeRow("L2:A", "L2:C", 4, false),
                new SubwayGraph.EdgeRow("L1:A", "L2:A", 5, true),
                new SubwayGraph.EdgeRow("L2:C", "L1:C", 5, true));
        Map<String, SubwayGraph.Reach> r = new SubwayGraph(hubs, edges, "t").reachFrom("GA");
        assertThat(r.get("GA").minutes()).isZero();
        assertThat(r.get("GC").minutes()).isEqualTo(4);
        assertThat(r.get("GC").transfers()).isZero();   // 출발역 환승은 세지 않는다 (다중 출발점)
        assertThat(r.get("GB").minutes()).isEqualTo(5);
    }

    @Test
    void kakaoRoutePicksShortestRouteAndCountsTransferWalk() throws Exception {
        JsonNode body = mapper.readTree("""
                {"routes":[
                  {"properties":{"totalTime":3000,"transfers":2},"steps":[]},
                  {"properties":{"totalTime":2400,"transfers":1},"steps":[
                     {"properties":{"type":"SUBWAY","time":900},
                      "path":{"points":[[126.9,37.5],[126.95,37.55]]}},
                     {"properties":{"type":"WALKING","time":240}},
                     {"properties":{"type":"BUS","time":900},
                      "path":{"points":[[126.95,37.55],["invalid",37.56]]}}]}
                ]}""");
        TransitRouteClient.RouteResult r = parseRoute(200, body);
        assertThat(r.ok()).isTrue();
        assertThat(r.minutes()).isEqualTo(40);
        assertThat(r.transfers()).isEqualTo(1);
        assertThat(r.walkingMinutes()).isEqualTo(4);
        assertThat(r.legs()).extracting(TransitRouteClient.RouteLeg::mode)
                .containsExactly(TransitRouteClient.Mode.SUBWAY, TransitRouteClient.Mode.WALKING, TransitRouteClient.Mode.BUS);
        assertThat(r.legs().getFirst().points()).containsExactly(
                new TransitRouteClient.RoutePoint(37.5, 126.9), new TransitRouteClient.RoutePoint(37.55, 126.95));
        assertThat(r.legs().get(1).durationSeconds()).isEqualTo(240);
        assertThat(r.legs().get(2).points()).isEmpty();
    }

    @Test
    void kakaoRouteQuotaAndEmpty() throws Exception {
        assertThat(parseRoute(200, mapper.readTree("{\"code\":-10,\"msg\":\"quota\"}")).status())
                .isEqualTo(TransitRouteClient.Status.QUOTA_EXCEEDED);
        assertThat(parseRoute(200, mapper.readTree("{\"routes\":[]}")).status())
                .isEqualTo(TransitRouteClient.Status.ROUTE_NOT_FOUND);
        // 5xx 는 일시적 장애라 다시 시도할 만하고, 4xx 는 아니다 (16.3 재시도)
        assertThat(parseRoute(500, null).status()).isEqualTo(TransitRouteClient.Status.API_UNAVAILABLE);
        assertThat(parseRoute(500, null).status().retryable()).isTrue();
        assertThat(parseRoute(400, mapper.readTree("{}")).status()).isEqualTo(TransitRouteClient.Status.API_ERROR);
        assertThat(parseRoute(400, mapper.readTree("{}")).status().retryable()).isFalse();
        assertThat(parseRoute(429, null).status()).isEqualTo(TransitRouteClient.Status.QUOTA_EXCEEDED);
    }

    @Test
    void kakaoPlaceSearchSeparatesBarsFromRestaurants() throws Exception {
        JsonNode body = mapper.readTree("""
                {"documents":[
                  {"id":"1","place_name":"가","category_name":"음식점 > 한식 > 냉면","road_address_name":"서울 1",
                   "distance":"120","place_url":"http://place.map.kakao.com/1","phone":"02-123-4567",
                   "x":"126.9784","y":"37.5665"},
                  {"id":"2","place_name":"나","category_name":"음식점 > 술집 > 호프,요리주점","address_name":"서울 2",
                   "distance":"200"}]}""");
        Method m = KakaoPlaceSearchClient.class.getDeclaredMethod("parse", Visit.class, JsonNode.class);
        m.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<com.example.meetpoint.location.PlaceSearchClient.Place> restaurants =
                (List<com.example.meetpoint.location.PlaceSearchClient.Place>) m.invoke(null, Visit.RESTAURANT, body);
        @SuppressWarnings("unchecked")
        List<com.example.meetpoint.location.PlaceSearchClient.Place> bars =
                (List<com.example.meetpoint.location.PlaceSearchClient.Place>) m.invoke(null, Visit.BAR, body);
        assertThat(restaurants).extracting(p -> p.name()).containsExactly("가");
        assertThat(restaurants.get(0).category()).isEqualTo("한식");
        assertThat(restaurants.get(0).distanceMeters()).isEqualTo(120);
        assertThat(bars).extracting(p -> p.name()).containsExactly("나");
        assertThat(bars.get(0).address()).isEqualTo("서울 2");
        assertThat(restaurants.get(0).phone()).isEqualTo("02-123-4567");
        assertThat(bars.get(0).phone()).isNull();
        assertThat(restaurants.get(0).lat()).isEqualTo(37.5665);
        assertThat(restaurants.get(0).lng()).isEqualTo(126.9784);
        assertThat(bars.get(0).lat()).isNull();
        // 가게 정보 보강: 세부 분류와 전화번호 (없으면 null)
        assertThat(restaurants.get(0).detailCategory()).isEqualTo("냉면");
        assertThat(restaurants.get(0).phone()).isEqualTo("02-123-4567");
        assertThat(bars.get(0).phone()).isNull();
    }

    @Test
    void d41_leisurePlacesFilteredByKakaoCategory() throws Exception {
        JsonNode body = mapper.readTree("""
                {"documents":[
                  {"id":"1","place_name":"코인노래방","category_name":"가정,생활 > 여가시설 > 노래방 > 코인노래방",
                   "road_address_name":"서울 1","distance":"90"},
                  {"id":"2","place_name":"노래방 근처 식당","category_name":"음식점 > 한식","road_address_name":"서울 2",
                   "distance":"100"},
                  {"id":"3","place_name":"작심스터디카페","category_name":"서비스,산업 > 전문대행 > 공간대여 > 스터디카페,스터디룸",
                   "road_address_name":"서울 3","distance":"120"}]}""");
        Method m = KakaoPlaceSearchClient.class.getDeclaredMethod("parse", Visit.class, JsonNode.class);
        m.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<com.example.meetpoint.location.PlaceSearchClient.Place> karaoke =
                (List<com.example.meetpoint.location.PlaceSearchClient.Place>) m.invoke(null, Visit.KARAOKE, body);
        @SuppressWarnings("unchecked")
        List<com.example.meetpoint.location.PlaceSearchClient.Place> study =
                (List<com.example.meetpoint.location.PlaceSearchClient.Place>) m.invoke(null, Visit.STUDY, body);
        assertThat(karaoke).extracting(p -> p.name()).containsExactly("코인노래방");
        assertThat(karaoke.get(0).category()).isEqualTo("노래방");   // "여가시설" 대신 종류 이름
        assertThat(karaoke.get(0).detailCategory()).isEqualTo("코인노래방");
        assertThat(study).extracting(p -> p.category()).containsExactly("스터디카페");
        // 음식 분류는 여가 업소를 받지 않는다
        assertThat(KakaoPlaceSearchClient.class.getDeclaredMethod("fits", Visit.class, String.class)).isNotNull();
    }

    @Test
    void transitStepsKeepLineAndEndpointsWithoutInventingMissingValues() throws Exception {
        var route = parseRoute(200, mapper.readTree("""
                {"routes":[{"properties":{"totalTime":1500},"steps":[
                    {"properties":{"type":"WALKING","time":180,"stops":[{"name":"개인 위치"}]}},
                    {"properties":{"type":"BUS","time":720,"vehicles":[{"name":"123"},{"name":"123"}],
                         "stops":[{"name":"출발 정류장"},{"name":"중간 정류장"},{"name":"하차 정류장"}]}},
                    {"properties":{"type":"SUBWAY","time":600,"vehicles":[{"name":"2호선"}]}}
                ]}]}"""));
        assertThat(route.legs().get(0).boardingStop()).isNull();
        assertThat(route.legs().get(1).lineNames()).containsExactly("123");
        assertThat(route.legs().get(1).boardingStop()).isEqualTo("출발 정류장");
        assertThat(route.legs().get(1).alightingStop()).isEqualTo("하차 정류장");
        assertThat(route.legs().get(2).lineNames()).containsExactly("2호선");
        assertThat(route.legs().get(2).alightingStop()).isNull();
    }

    private static TransitRouteClient.RouteResult parseRoute(int status, JsonNode body) throws Exception {
        Method m = KakaoTransitRouteClient.class.getDeclaredMethod("parse", int.class, JsonNode.class);
        m.setAccessible(true);
        return (TransitRouteClient.RouteResult) m.invoke(null, status, body);
    }
}
