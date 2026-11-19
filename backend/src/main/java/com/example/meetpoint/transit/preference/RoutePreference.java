package com.example.meetpoint.transit.preference;

import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import java.util.Comparator;
import java.util.List;

/**
 * 선호 경로 선택 (명세서 4.4). 경로 선택(개인)은 지역 선택(그룹)과 독립이다.
 *
 * <ol>
 *   <li>후보 중 최단 시간 t_min</li>
 *   <li>우회 허용: t ≤ min(t_min + 15분, 1.3 × t_min) [가설]</li>
 *   <li>선호대로: 지하철·버스 우선은 해당 수단 탑승 비율(수단 시간 ÷ 전체 탑승 시간) 최대, 최소 환승은 환승 최소,
 *       최적은 최단. 동률이면 짧은 경로</li>
 *   <li>구간 시간이 없어 비율을 못 구하면 최적으로 대체하고 그 사실을 알린다</li>
 * </ol>
 */
public final class RoutePreference {

    static final int DETOUR_MINUTES = 15;
    static final double DETOUR_RATIO = 1.3;
    private static final double EPS = 1e-9;

    private RoutePreference() {
    }

    /**
     * @param route           고른 경로
     * @param preferenceScore 선호 충족도 0~100 (명세서 10.3 S_pref). 순위에는 쓰지 않는 참고값
     * @param fallback        선호를 적용하지 못하고 최적으로 대체했으면 true
     */
    public record Choice(RouteResult route, Double preferenceScore, boolean fallback) {
    }

    public static Choice choose(List<RouteResult> options, TransitPreference preference) {
        TransitPreference pref = preference == null ? TransitPreference.OPTIMAL : preference;
        List<RouteResult> ok = options.stream().filter(RouteResult::ok).toList();
        if (ok.isEmpty()) {
            return new Choice(options.get(0), null, false);   // 실패 그대로
        }
        int tMin = ok.stream().mapToInt(RouteResult::minutes).min().orElseThrow();
        double allowed = Math.min(tMin + DETOUR_MINUTES, DETOUR_RATIO * tMin);
        List<RouteResult> within = ok.stream().filter(r -> r.minutes() <= allowed + EPS).toList();
        Comparator<RouteResult> shorter = Comparator.comparingInt(RouteResult::minutes);
        RouteResult fastest = within.stream().min(shorter).orElseThrow();

        return switch (pref) {
            case OPTIMAL -> new Choice(fastest, 100.0, false);
            case MIN_TRANSFER -> {
                RouteResult best = within.stream()
                        .min(Comparator.comparingInt(RouteResult::transfers).thenComparing(shorter)).orElseThrow();
                yield new Choice(best, 100.0, false);
            }
            case SUBWAY_FIRST, BUS_FIRST -> {
                Mode mode = pref == TransitPreference.SUBWAY_FIRST ? Mode.SUBWAY : Mode.BUS;
                if (within.stream().anyMatch(r -> share(r, mode) == null)) {
                    yield new Choice(fastest, share(fastest, mode) == null ? null : 100 * share(fastest, mode), true);
                }
                RouteResult best = within.stream()
                        .sorted(shorter)
                        .reduce((a, b) -> share(b, mode) > share(a, mode) + EPS ? b : a)
                        .orElseThrow();
                yield new Choice(best, round1(100 * share(best, mode)), false);
            }
        };
    }

    /** 해당 수단 탑승 비율 (수단 탑승 시간 ÷ 전체 탑승 시간). 탑승 구간 시간이 하나라도 없으면 null. */
    static Double share(RouteResult r, Mode mode) {
        double ride = 0;
        double target = 0;
        boolean anyRide = false;
        for (RouteLeg leg : r.legs()) {
            if (leg.mode() == Mode.WALKING) {
                continue;
            }
            if (leg.mode() == Mode.UNKNOWN || leg.mode() == Mode.BUS_AND_SUBWAY || leg.durationSeconds() == null) {
                return null;
            }
            anyRide = true;
            ride += leg.durationSeconds();
            if (leg.mode() == mode) {
                target += leg.durationSeconds();
            }
        }
        if (!anyRide) {
            return null;
        }
        return ride == 0 ? 0.0 : target / ride;
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
