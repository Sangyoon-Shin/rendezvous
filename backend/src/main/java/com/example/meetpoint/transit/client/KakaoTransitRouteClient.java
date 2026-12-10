package com.example.meetpoint.transit.client;

import com.example.meetpoint.common.kakao.KakaoHttp;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 카카오 대중교통 경로 (GET /v2/routing/publictraffic, Phase 0 확인).
 * 응답 경로는 소요 시간순이 아니므로 직접 최단을 고른다 (명세서 4.4). 응답은 저장하지 않는다 (17.4).
 */
@Component
public class KakaoTransitRouteClient implements TransitRouteClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoTransitRouteClient.class);

    private final KakaoHttp http;

    public KakaoTransitRouteClient(KakaoHttp http) {
        this.http = http;
    }

    public boolean configured() {
        return http.configured();
    }

    @Override
    public RouteResult route(double fromLat, double fromLon, double toLat, double toLon) {
        return routes(fromLat, fromLon, toLat, toLon).get(0);
    }

    /** 카카오가 준 경로 전부 (소요 시간순). 실패면 실패 결과 하나. 호출은 1회 (명세서 4.4). */
    @Override
    public List<RouteResult> routes(double fromLat, double fromLon, double toLat, double toLon) {
        KakaoHttp.Response r;
        try {
            r = http.get("/v2/routing/publictraffic?start_x=" + fromLon + "&start_y=" + fromLat
                    + "&end_x=" + toLon + "&end_y=" + toLat);
        } catch (KakaoHttp.QuotaExceededException e) {
            return List.of(RouteResult.fail(Status.QUOTA_EXCEEDED, e.getMessage()));
        } catch (KakaoHttp.KakaoCallException e) {
            boolean timeout = e.getCause() instanceof java.net.http.HttpTimeoutException;
            log.warn("Kakao route call failed: {}", e.getMessage());
            return List.of(RouteResult.fail(timeout ? Status.API_TIMEOUT : Status.API_UNAVAILABLE, e.getMessage()));
        }
        return parseAll(r.status(), r.body());
    }

    /** 가장 빠른 경로 하나 (이전 형식, 테스트용). */
    static RouteResult parse(int httpStatus, JsonNode body) {
        return parseAll(httpStatus, body).get(0);
    }

    /** 응답의 경로 전부를 소요 시간순으로. 실패면 실패 결과 하나만. */
    static List<RouteResult> parseAll(int httpStatus, JsonNode body) {
        if (httpStatus == 429 || (body != null && body.path("code").asInt(0) == -10)) {
            return List.of(RouteResult.fail(Status.QUOTA_EXCEEDED, "카카오 호출 한도 초과"));
        }
        if (httpStatus >= 500 || body == null) {
            return List.of(RouteResult.fail(Status.API_UNAVAILABLE, "카카오 응답 오류 HTTP " + httpStatus));
        }
        if (httpStatus >= 400) {
            return List.of(RouteResult.fail(Status.API_ERROR, "카카오 응답 오류 HTTP " + httpStatus));
        }
        List<RouteResult> out = new ArrayList<>();
        for (JsonNode route : body.path("routes")) {
            if (route.path("properties").path("totalTime").isNumber()) {
                out.add(option(route));
            }
        }
        if (out.isEmpty()) {
            return List.of(RouteResult.fail(Status.ROUTE_NOT_FOUND, "경로 없음"));
        }
        out.sort(java.util.Comparator.comparingInt(RouteResult::minutes));   // 제공자는 시간순이 아니다 (4.4-5)
        return out;
    }

    private static RouteResult option(JsonNode best) {
        double walkSeconds = 0;
        List<RouteLeg> legs = new ArrayList<>();
        for (JsonNode step : best.path("steps")) {
            JsonNode p = step.path("properties");
            Mode mode = mode(p.path("type"));
            JsonNode time = p.path("time");
            if (mode == Mode.WALKING) {
                walkSeconds += time.asDouble(0);
            }
            Integer duration = time.isIntegralNumber() && time.asInt() >= 0 ? time.asInt() : null;
            List<RoutePoint> points = routePoints(step.path("path").path("points"));
            if (mode == Mode.BUS || mode == Mode.SUBWAY) {
                List<String> lines = new ArrayList<>();
                for (JsonNode vehicle : p.path("vehicles")) {
                    String name = nameOf(vehicle);
                    if (name != null && !lines.contains(name)) {
                        lines.add(name);
                    }
                }
                JsonNode stops = p.path("stops");
                legs.add(new RouteLeg(mode, duration, points, lines,
                        stops.size() >= 2 ? nameOf(stops.path(0)) : null,
                        stops.size() >= 2 ? nameOf(stops.path(stops.size() - 1)) : null));
            } else {
                legs.add(new RouteLeg(mode, duration, points));
            }
        }
        JsonNode props = best.path("properties");
        Mode routeMode = mode(props.path("type"));
        if (legs.stream().noneMatch(leg -> leg.mode() != Mode.UNKNOWN) && routeMode != Mode.UNKNOWN) {
            legs.addFirst(new RouteLeg(routeMode, null, List.of()));
        }
        return new RouteResult(Status.OK, (int) Math.round(props.path("totalTime").asDouble() / 60),
                props.path("transfers").asInt(0), (int) Math.round(walkSeconds / 60), null, legs);
    }

    private static String nameOf(JsonNode node) {
        JsonNode name = node.path("name");
        return name.isString() && !name.asString().isBlank() ? name.asString().strip() : null;
    }

    private static Mode mode(JsonNode field) {
        return switch (field.asString("")) {
            case "BUS" -> Mode.BUS;
            case "SUBWAY" -> Mode.SUBWAY;
            case "WALKING" -> Mode.WALKING;
            case "BUS_AND_SUBWAY" -> Mode.BUS_AND_SUBWAY;
            default -> Mode.UNKNOWN;
        };
    }

    private static List<RoutePoint> routePoints(JsonNode points) {
        if (!points.isArray()) {
            return List.of();
        }
        List<RoutePoint> path = new ArrayList<>();
        for (JsonNode pair : points) {
            if (!pair.isArray() || pair.size() < 2 || !pair.get(0).isNumber() || !pair.get(1).isNumber()) {
                return List.of();
            }
            double lng = pair.get(0).asDouble();
            double lat = pair.get(1).asDouble();
            if (!Double.isFinite(lat) || !Double.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
                return List.of();
            }
            path.add(new RoutePoint(lat, lng));
        }
        return path.size() >= 2 ? path : List.of();
    }
}
