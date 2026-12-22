package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.recommendation.Origins.Access;
import com.example.meetpoint.recommendation.Origins.AccessMode;
import com.example.meetpoint.recommendation.Origins.Origin;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RoutePoint;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.ArrayList;
import java.util.List;

/**
 * 우리 지하철 노선 데이터로 그리는 경로 (12-22 상윤). 카카오 경로는 저장할 수 없어서(명세서 17.4)
 * 추정 모드와, 추천 결과가 메모리에서 지워진 뒤의 확정 장소 지도는 이 경로로 그린다. 외부 호출이 없어 언제든 다시 만든다.
 * 선은 지나는 역을 차례로 잇는다. 환승역은 묶음의 가운데가 아니라 타고 내리는 노선의 역 자리를 쓴다. 시간은 추정값이다.
 */
public final class GraphRoutes {

    /** @param minutes 도보 + 대기 + 탑승 추정 (분) */
    public record Route(int minutes, int transfers, List<RouteLeg> legs) {
    }

    private GraphRoutes() {
    }

    /** 출발지에서 도착점(역 또는 상권 중심)까지 가장 빠른 추정 경로. 이어진 역이 없으면 null. */
    public static Route route(StationData data, Origin from, StationArea to) {
        double direct = from.walkTo(to);
        if (direct <= Origins.WALK_ONLY_MINUTES) {
            return walk(from, to, direct);
        }
        Access access = null;
        SubwayGraph.Path path = null;
        double best = from.accessTo(to.id()) == null ? Double.POSITIVE_INFINITY : direct;
        for (Access a : from.access()) {
            SubwayGraph.Path p = a.station().id().equals(to.id()) ? null : data.graph().path(a.station().id(), to.id());
            if (p == null) {
                continue;
            }
            double t = a.minutes() + RecommendationRules.WAIT_MINUTES + p.minutes() + to.arrivalWalkMinutes();
            if (t < best) {
                best = t;
                access = a;
                path = p;
            }
        }
        if (path == null) {
            return Double.isInfinite(best) ? null : walk(from, to, direct);
        }
        List<RouteLeg> legs = new ArrayList<>();
        RoutePoint home = new RoutePoint(from.lat(), from.lng());
        // 버스로 가는 구간은 출발 좌표를 넣지 않는다: 다른 사람에게 보일 때 처음 도보만 빠지고 탈것은 남기 때문 (D-59)
        RoutePoint at = point(data, path.rides().get(0).stops().get(0));
        if (access.mode() == AccessMode.BUS) {
            legs.add(new RouteLeg(Mode.BUS, seconds(access.minutes()), List.of()));
        } else if (seconds(access.minutes()) > 0) {
            legs.add(new RouteLeg(Mode.WALKING, seconds(access.minutes()), List.of(home, at)));
        }
        for (SubwayGraph.Ride r : path.rides()) {
            List<StationArea> stops = r.groupIds().stream().map(data::area).filter(java.util.Objects::nonNull).toList();
            List<RoutePoint> points = new ArrayList<>();
            RoutePoint first = point(data, r.stops().get(0));
            if (!at.equals(first)) {
                points.add(at);   // 갈아타러 걷는 만큼 선이 끊기지 않게 앞 노선에서 이어 준다
            }
            r.stops().forEach(s -> points.add(point(data, s)));
            at = points.get(points.size() - 1);
            legs.add(new RouteLeg(Mode.SUBWAY, seconds(r.minutes()), points,
                    List.of(r.lineName()), stop(stops.get(0)), stop(stops.get(stops.size() - 1))));
        }
        if (to.arrivalWalkMinutes() > 0) {
            legs.add(new RouteLeg(Mode.WALKING, seconds(to.arrivalWalkMinutes()),
                    List.of(at, new RoutePoint(to.destLat(), to.destLon()))));
        }
        return new Route((int) Math.round(best), path.transfers(), legs);
    }

    private static Route walk(Origin from, StationArea to, double minutes) {
        return new Route((int) Math.round(minutes), 0, List.of(new RouteLeg(Mode.WALKING, seconds(minutes),
                List.of(new RoutePoint(from.lat(), from.lng()), new RoutePoint(to.destLat(), to.destLon())))));
    }

    private static RoutePoint point(StationData data, SubwayGraph.Hub h) {
        if (h.lat() != null && h.lon() != null) {
            return new RoutePoint(h.lat(), h.lon());
        }
        StationArea s = data.area(h.groupId());
        return new RoutePoint(s.lat(), s.lon());
    }

    /** 화면이 뒤에 "역"을 붙인다: "잠실(송파구청)" → "잠실", "서울역" → "서울" */
    private static String stop(StationArea s) {
        return s.name().replaceFirst("\\(.*\\)$", "").replaceFirst("(?<=.)역$", "");
    }

    private static int seconds(double minutes) {
        return (int) Math.round(minutes * 60);
    }
}
