package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.location.PlaceSearchClient;
import com.example.meetpoint.location.PlaceSearchClient.Place;
import com.example.meetpoint.purpose.Subpurpose.Visit;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 테스트용 작은 도시: 한 노선 위 역 S0..S(n-1), 역 사이 1.5km·3분. */
final class Fixtures {

    static final double LAT = 37.55;
    static final double LON0 = 126.90;
    static final double STEP_LON = 1500 / (111_320 * Math.cos(Math.toRadians(LAT)));

    private Fixtures() {
    }

    static Map<String, Double> metrics(double restaurants, double menuKinds, double cafesNear, double barsNear,
                                       double walkToCluster, double cafes5) {
        Map<String, Double> m = new HashMap<>();
        m.put("restaurant_500m", restaurants);
        m.put("bar_500m", restaurants / 5);
        m.put("cafe_500m", restaurants / 3);
        m.put("food_all_500m", restaurants * 1.5);
        m.put("restaurant_small_kinds_500m", menuKinds + 3);
        m.put("commercial_activity_pct", Math.min(100, restaurants / 10));
        m.put("menu_small_kinds_5min", menuKinds);
        m.put("cafes_near_food_cluster_5min", cafesNear);
        m.put("bars_near_food_cluster_5min", barsNear);
        m.put("walk_to_food_cluster_min", walkToCluster);
        m.put("cafes_5min", cafes5);
        return m;
    }

    /** @param metrics 역별 지표 (null 이면 지표 없는 역) */
    static StationData city(List<Map<String, Double>> metrics) {
        List<SubwayGraph.Hub> hubs = new ArrayList<>();
        List<SubwayGraph.EdgeRow> edges = new ArrayList<>();
        Map<String, StationArea> areas = new HashMap<>();
        for (int i = 0; i < metrics.size(); i++) {
            String id = "S" + i;
            hubs.add(new SubwayGraph.Hub("L1:" + id, "L1", "1호선", id, id));
            if (i > 0) {
                edges.add(new SubwayGraph.EdgeRow("L1:S" + (i - 1), "L1:" + id, 3, false));
                edges.add(new SubwayGraph.EdgeRow("L1:" + id, "L1:S" + (i - 1), 3, false));
            }
            Map<String, Double> m = metrics.get(i) == null ? Map.of() : metrics.get(i);
            areas.put(id, new StationArea(id, "역" + i, List.of("1호선"), LAT, LON0 + i * STEP_LON,
                    "서울특별시 테스트구", m));
        }
        return new StationData(new SubwayGraph(hubs, edges, "test"), areas, "서울", "2026-09", "test");
    }

    static int index(double lon) {
        return (int) Math.round((lon - LON0) / STEP_LON);
    }

    /** 역 간격 수 × perStop 분 + extra(도착역) 분, 환승은 transfers(도착역). */
    static TransitRouteClient routes(double perStop, Map<Integer, Integer> extra, Map<Integer, Integer> transfers) {
        return (fromLat, fromLon, toLat, toLon) -> {
            int to = index(toLon);
            int stops = Math.abs(index(fromLon) - to);
            return TransitRouteClient.RouteResult.ok((int) Math.round(stops * perStop) + extra.getOrDefault(to, 0),
                    transfers.getOrDefault(to, 0), 0);
        };
    }

    /** 역마다 음식점 4곳(업종 다름), 카페 3곳, 주점 3곳을 돌려주는 가짜 장소 검색. */
    static PlaceSearchClient places() {
        return (kind, lat, lon, radius) -> {
            int s = index(lon);
            List<Place> out = new ArrayList<>();
            String[] cats = kind == Visit.RESTAURANT ? new String[] {"한식", "일식", "중식", "양식"}
                    : kind == Visit.CAFE ? new String[] {"카페", "카페", "카페"} : new String[] {"술집", "술집", "술집"};
            for (int i = 0; i < cats.length; i++) {
                out.add(new Place("kakao:" + kind + s + "-" + i, kind + "가게" + i, cats[i], cats[i],
                        "서울 테스트로 " + i, 80 + i * 60, null));
            }
            return out;
        };
    }
}
