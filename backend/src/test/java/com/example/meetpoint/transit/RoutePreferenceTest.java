package com.example.meetpoint.transit;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.client.TransitRouteClient.Status;
import com.example.meetpoint.transit.preference.RoutePreference;
import com.example.meetpoint.transit.preference.TransitPreference;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 선호 경로 선택 (명세서 4.4, 22.1 "같은 출발지에서 교통 선호만 다른 경우", "선호 경로가 없는 경우"). */
class RoutePreferenceTest {

    /** 구간: "S10" = 지하철 10분, "B5" = 버스 5분, "W3" = 도보 3분 */
    private static RouteResult route(int total, int transfers, String... legs) {
        List<RouteLeg> out = new ArrayList<>();
        for (String l : legs) {
            Mode m = switch (l.charAt(0)) {
                case 'S' -> Mode.SUBWAY;
                case 'B' -> Mode.BUS;
                case 'W' -> Mode.WALKING;
                default -> Mode.UNKNOWN;
            };
            Integer sec = l.length() > 1 ? Integer.parseInt(l.substring(1)) * 60 : null;
            out.add(new RouteLeg(m, sec, List.of()));
        }
        return new RouteResult(Status.OK, total, transfers, 0, null, out);
    }

    // 최단 40분(지하철 위주, 환승 2), 44분(버스만, 환승 0), 48분(지하철만, 환승 1), 60분(우회 범위 밖, 지하철만)
    private final RouteResult fast = route(40, 2, "S20", "W3", "B10", "W2", "S5");
    private final RouteResult bus = route(44, 0, "B40");
    private final RouteResult subway = route(48, 1, "S25", "W4", "S15");
    private final RouteResult far = route(60, 0, "S55");
    private final List<RouteResult> options = List.of(far, subway, bus, fast);   // 시간순이 아님

    @Test
    void optimalTakesFastest() {
        var c = RoutePreference.choose(options, TransitPreference.OPTIMAL);
        assertThat(c.route()).isSameAs(fast);
        assertThat(c.preferenceScore()).isEqualTo(100.0);
    }

    @Test
    void sameOriginDifferentPreferenceGivesDifferentRoutes() {
        assertThat(RoutePreference.choose(options, TransitPreference.BUS_FIRST).route()).isSameAs(bus);
        assertThat(RoutePreference.choose(options, TransitPreference.SUBWAY_FIRST).route()).isSameAs(subway);
        assertThat(RoutePreference.choose(options, TransitPreference.MIN_TRANSFER).route()).isSameAs(bus);
        assertThat(RoutePreference.choose(options, TransitPreference.SUBWAY_FIRST).preferenceScore()).isEqualTo(100.0);
    }

    @Test
    void detourLimitExcludesRoutesTooSlow() {
        // 허용: min(40 + 15, 1.3 × 40 = 52) = 52분 → 60분 지하철만 경로는 빠진다
        var onlySubwayFar = List.of(fast, far);
        var c = RoutePreference.choose(onlySubwayFar, TransitPreference.SUBWAY_FIRST);
        assertThat(c.route()).isSameAs(fast);
        assertThat(c.preferenceScore()).isEqualTo(71.4);   // 지하철 25 / 탑승 35
    }

    @Test
    void tieGoesToShorterRoute() {
        var a = route(50, 1, "B30");
        var b = route(45, 1, "B30");
        assertThat(RoutePreference.choose(List.of(a, b), TransitPreference.BUS_FIRST).route()).isSameAs(b);
        assertThat(RoutePreference.choose(List.of(a, b), TransitPreference.MIN_TRANSFER).route()).isSameAs(b);
    }

    @Test
    void missingSegmentTimesFallBackToOptimal() {
        var noTimes = route(41, 0, "B");   // 구간 시간 없음
        var c = RoutePreference.choose(List.of(fast, noTimes), TransitPreference.BUS_FIRST);
        assertThat(c.fallback()).isTrue();
        assertThat(c.route()).isSameAs(fast);
        // 최소 환승은 환승 수만 보면 되므로 구간 시간이 없어도 적용된다
        var m = RoutePreference.choose(List.of(fast, noTimes), TransitPreference.MIN_TRANSFER);
        assertThat(m.fallback()).isFalse();
        assertThat(m.route()).isSameAs(noTimes);
    }

    @Test
    void failuresPassThrough() {
        var fail = RouteResult.fail(Status.ROUTE_NOT_FOUND, "없음");
        var c = RoutePreference.choose(List.of(fail), TransitPreference.BUS_FIRST);
        assertThat(c.route().ok()).isFalse();
        assertThat(c.preferenceScore()).isNull();
    }
}
