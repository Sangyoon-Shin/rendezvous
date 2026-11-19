package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.client.TransitRouteClient.Status;
import com.example.meetpoint.transit.preference.TransitPreference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 교통 선호가 추천에 반영되는지 (명세서 4.4, 22.1). */
class PreferenceRecommendationTest {

    private static RouteResult option(int minutes, int transfers, Mode mode, Integer seconds) {
        return new RouteResult(Status.OK, minutes, transfers, 0, null, List.of(new RouteLeg(mode, seconds, List.of())));
    }

    /** 모든 출발·도착에: 지하철 30분(환승 1) / 버스 36분(환승 0) 두 경로. */
    private static final TransitRouteClient TWO_OPTIONS = new TransitRouteClient() {
        @Override
        public RouteResult route(double fLat, double fLon, double tLat, double tLon) {
            return routes(fLat, fLon, tLat, tLon).get(0);
        }

        @Override
        public List<RouteResult> routes(double fLat, double fLon, double tLat, double tLon) {
            return List.of(option(36, 0, Mode.BUS, 36 * 60), option(30, 1, Mode.SUBWAY, 30 * 60));
        }
    };

    private static StationData city() {
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            m.add(Fixtures.metrics(300, 15, 12, 10, 4, 15));
        }
        return Fixtures.city(m);
    }

    private static Participant p(String name, String station, int limit, TransitPreference pref) {
        return new Participant(name, null, station, limit, null, null, pref);
    }

    private static RecommendationResult run(TransitRouteClient client, Participant... ps) {
        return new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "kakao", 40, 4))
                .recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL, List.of(ps)), city(), client);
    }

    private static RecommendationResult.ParticipantTravel travel(RecommendationResult r, String name) {
        return r.recommendations().stream()
                .flatMap(c -> c.participants().stream())
                .filter(t -> t.nickname().equals(name) && t.durationMinutes() > 20)   // 걸어서 가는 자기 역 카드 제외
                .findFirst().orElseThrow();
    }

    @Test
    void samePlaceDifferentPreferenceGetsDifferentRoute() {
        RecommendationResult r = run(TWO_OPTIONS,
                p("최적", "S0", 90, TransitPreference.OPTIMAL),
                p("버스", "S0", 90, TransitPreference.BUS_FIRST),
                p("환승", "S0", 90, TransitPreference.MIN_TRANSFER));
        assertThat(travel(r, "최적").durationMinutes()).isEqualTo(30);
        assertThat(travel(r, "버스").durationMinutes()).isEqualTo(36);
        assertThat(travel(r, "버스").preference()).isEqualTo("BUS_FIRST");
        assertThat(travel(r, "버스").preferenceScore()).isEqualTo(100.0);
        assertThat(travel(r, "환승").transferCount()).isZero();
        assertThat(r.warnings()).noneMatch(w -> w.code().equals("PREFERENCE_UNAVAILABLE"));
    }

    @Test
    void identicalOriginsShareOneCallPerCandidate() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        TransitRouteClient counting = new TransitRouteClient() {
            @Override
            public RouteResult route(double a, double b, double c, double d) {
                return routes(a, b, c, d).get(0);
            }

            @Override
            public List<RouteResult> routes(double a, double b, double c, double d) {
                calls.incrementAndGet();
                return TWO_OPTIONS.routes(a, b, c, d);
            }
        };
        RecommendationResult one = run(counting, p("가", "S0", 90, TransitPreference.OPTIMAL),
                p("나", "S5", 90, TransitPreference.OPTIMAL));
        int base = calls.getAndSet(0);
        RecommendationResult same = run(counting, p("가", "S0", 90, TransitPreference.OPTIMAL),
                p("나", "S5", 90, TransitPreference.OPTIMAL), p("다", "S0", 90, TransitPreference.BUS_FIRST),
                p("라", "S0", 90, TransitPreference.SUBWAY_FIRST));
        assertThat(calls.get()).isEqualTo(base);                       // 같은 출발지 3명이 호출을 늘리지 않음
        assertThat(same.usage().routeCalls()).isEqualTo(one.usage().routeCalls());
        assertThat(travel(same, "다").durationMinutes()).isEqualTo(36); // 같은 응답에서 각자 선호대로
        assertThat(travel(same, "가").durationMinutes()).isEqualTo(30);
    }

    @Test
    void travelLimitIsJudgedOnThePreferredRoute() {
        // 버스 우선은 36분 경로를 타므로 제한 33분이면 통과하지 못한다 (지하철이면 30분이어도)
        RecommendationResult r = run(TWO_OPTIONS,
                p("가", "S0", 90, TransitPreference.OPTIMAL),
                p("버스", "S0", 33, TransitPreference.BUS_FIRST));
        assertThat(r.recommendations()).allSatisfy(c -> c.participants().stream()
                .filter(t -> t.nickname().equals("버스"))
                .forEach(t -> assertThat(t.durationMinutes()).isLessThanOrEqualTo(33)));
    }

    @Test
    void preferenceThatCannotBeAppliedIsAnnounced() {
        TransitRouteClient noSegmentTimes = new TransitRouteClient() {
            @Override
            public RouteResult route(double a, double b, double c, double d) {
                return option(30, 1, Mode.SUBWAY, null);
            }
        };
        RecommendationResult r = run(noSegmentTimes,
                p("가", "S0", 90, TransitPreference.OPTIMAL),
                p("나", "S1", 90, TransitPreference.SUBWAY_FIRST));
        assertThat(r.warnings()).anyMatch(w -> w.code().equals("PREFERENCE_UNAVAILABLE") && w.message().contains("나님"));
    }
}
