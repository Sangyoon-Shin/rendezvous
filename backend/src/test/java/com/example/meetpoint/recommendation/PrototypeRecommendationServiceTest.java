package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Card;
import com.example.meetpoint.transit.client.TransitRouteClient;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 명세서 22.6d 추천 표현 테스트 E1~E7 (외부 호출 없이 가짜 경로·장소). */
class PrototypeRecommendationServiceTest {

    private final RecommendationProperties props = new RecommendationProperties("서울", "kakao", 40, 4);
    private final PrototypeRecommendationService service =
            new PrototypeRecommendationService(null, null, Fixtures.places(), props);

    private static Participant p(String name, String origin, Integer limit) {
        return new Participant(name, origin, limit, null, null);
    }

    private RecommendationResult run(StationData data, TransitRouteClient routes, Subpurpose purpose,
                                     Participant... ps) {
        return service.recommend(new PrototypeRecommendationRequest(purpose, List.of(ps)), data, routes);
    }

    /** 8개 역: 가운데(S3, S4) 가 가깝고, 상권은 S6 가 가장 크다. */
    private static StationData city() {
        List<Map<String, Double>> m = new ArrayList<>();
        double[] restaurants = {50, 80, 120, 200, 210, 300, 900, 60};
        for (double r : restaurants) {
            m.add(Fixtures.metrics(r, 15, 12, 10, 4, 15));
        }
        return Fixtures.city(m);
    }

    @Test
    void midpointPicksNearestStationEvenWithNoPurposeMetricsAndExceededLimits() {
        List<Map<String, Double>> metrics = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            metrics.add(i == 3 ? Map.of() : Fixtures.metrics(300, 20, 10, 15, 3, 20));
        }
        StationData data = Fixtures.city(metrics);
        var participants = List.of(p("가", "S0", 15), p("나", "S2", 15), p("다", "S7", 15));
        var request = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL, participants);
        var result = service.recommend(request, data, Fixtures.routes(10, Map.of(), Map.of()), true);

        assertThat(result.recommendations()).singleElement().satisfies(card -> {
            assertThat(card.candidateAreaId()).isEqualTo("S3");
            assertThat(card.travel().allWithinLimits()).isFalse();
            assertThat(card.travel().blockedBy()).contains("가", "다");
            assertThat(card.participants().getFirst().withinLimit()).isFalse();
        });
        assertThat(result.usage().routeCalls()).isEqualTo(3);
    }

    @Test
    void midpointUsesStableStationIdForIdenticalCoordinates() {
        StationData city = city();
        var origin = city.area("S0");
        var other = new com.example.meetpoint.area.StationArea("A", "동일 좌표", origin.lines(),
                origin.lat(), origin.lon(), origin.address(), Map.of());
        var data = new StationData(city.graph(), Map.of(origin.id(), origin, other.id(), other),
                city.region(), city.dataAsOf(), city.analysisVersion());
        var o = new Origins.Origin(origin.lat(), origin.lon(), "역0역 근처", List.of());
        assertThat(PrototypeRecommendationService.midpointStation(data, List.of(o, o)).id()).isEqualTo("A");
    }

    @Test
    void e1_everyBenefitHasBasisAndEvidenceInsideVisitCandidates() {
        List<Map<String, Double>> m = new ArrayList<>();
        m.add(Fixtures.metrics(400, 24, 30, 40, 1.5, 30));   // 뚜렷하게 좋은 곳
        m.add(Fixtures.metrics(400, 10, 5, 5, 6, 5));
        m.add(Fixtures.metrics(400, 10, 5, 5, 6, 5));
        RecommendationResult r = run(Fixtures.city(m), Fixtures.routes(5, Map.of(), Map.of()),
                Subpurpose.DINING_MEAL, p("가", "S0", 60), p("나", "S2", 60));
        assertThat(r.recommendations()).isNotEmpty();
        int benefits = 0;
        for (Card c : r.recommendations()) {
            Set<String> visitIds = new HashSet<>();
            c.visitCandidates().forEach(v -> visitIds.add(v.placeId()));
            for (RecommendationResult.Benefit b : c.selectionBenefits()) {
                benefits++;
                assertThat(b.basis()).isNotNull();
                assertThat(visitIds).containsAll(b.evidencePlaceIds());
            }
            assertThat(c.visitCandidates()).hasSizeBetween(3, 6);
        }
        assertThat(benefits).isPositive();
        Card best = r.recommendations().stream().filter(c -> c.candidateAreaId().equals("S0")).findFirst().orElseThrow();
        assertThat(best.selectionBenefits()).extracting(RecommendationResult.Benefit::code)
                .contains("MENU_CHOICE");
        assertThat(best.selectionBenefits().get(0).detail()).contains("약");   // 추정 값은 '약' (10.11 규칙 4)
    }

    @Test
    void e2_similarCandidatesGetNoDifferentiatingTextButCommonSummary() {
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            m.add(Fixtures.metrics(300, 20, 15, 25, 2.5, 30));
        }
        RecommendationResult r = run(Fixtures.city(m), Fixtures.routes(5, Map.of(), Map.of(0, 1, 1, 1, 2, 1,
                3, 1, 4, 1, 5, 1)), Subpurpose.SOCIAL_GENERAL, p("가", "S0", 60), p("나", "S5", 60));
        assertThat(r.recommendations()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(r.recommendations()).allSatisfy(c -> assertThat(c.selectionBenefits()).isEmpty());
        assertThat(r.commonSummary()).isNotBlank();
    }

    @Test
    void e3_unverifiedInfoIsMarkedAndNeverUsedAsBenefit() {
        RecommendationResult r = run(city(), Fixtures.routes(5, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 60), p("나", "S7", 60));
        for (Card c : r.recommendations()) {
            assertThat(c.visitCandidates()).allSatisfy(v ->
                    assertThat(v.unverified()).contains("openingHours", "reservation"));
            assertThat(c.selectionBenefits()).allSatisfy(b ->
                    assertThat(b.text() + b.detail()).doesNotContain("예약", "영업"));
        }
    }

    @Test
    void e4_candidateOverAnyonesLimitIsExcluded_andNoCandidateNamesThem() {
        // 나 의 제한 20분: S0 에서 7개 역 거리 → 어디든 가도 가 또는 나 중 하나가 멀다
        RecommendationResult r = run(city(), Fixtures.routes(10, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 60), p("나", "S7", 20));
        for (Card c : r.recommendations()) {
            assertThat(c.participants()).allSatisfy(t ->
                    assertThat(t.durationMinutes()).isLessThanOrEqualTo(t.limitMinutes()));
        }
        RecommendationResult none = run(city(), Fixtures.routes(10, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 15), p("나", "S7", 15));
        assertThat(none.recommendations()).isEmpty();
        assertThat(none.noCandidateWithinLimits()).isNotNull();
        assertThat(none.noCandidateWithinLimits().blockingParticipants()).isNotEmpty();
        assertThat(none.noCandidateWithinLimits().message()).contains("15분").contains("가장 가까운 곳");
        assertThat(none.noCandidateWithinLimits().nearestMaxMinutes()).isGreaterThan(15);
    }

    @Test
    void e5_travelNotInRank_butTieWithinFivePointsPrefersSmallerTmax() {
        // S6 는 상권이 압도적이라 멀어도 1위 (Rank 차이 > 5)
        RecommendationResult r = run(city(), Fixtures.routes(4, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 60), p("나", "S1", 60));
        assertThat(r.recommendations().get(0).candidateAreaId()).isEqualTo("S6");

        List<Passed> tie = List.of(
                passed("S0", 80, 40), passed("S2", 77, 30), passed("S4", 60, 10));
        List<RecommendationRules.Passed<Object>> ranked = RecommendationRules.rank(asPassed(tie));
        assertThat(ranked).extracting(x -> x.area().id()).containsExactly("S2", "S0", "S4");
    }

    @Test
    void d37_clearlyCloserPlaceWinsWhenScoreGapIsSmall() {
        // 송도 두 사람 식사 (2026-11-24 실측 기록): 5점 밖이던 연수(6·20분)가 부평(27·40분)보다 앞으로
        List<Passed> songdo = List.of(passed("S0", 72.7, 40), passed("S2", 70.0, 32), passed("S4", 67.5, 20),
                passed("S6", 66.2, 39));
        assertThat(RecommendationRules.rank(asPassed(songdo))).extracting(x -> x.area().id())
                .containsExactly("S2", "S4", "S0");
        // SEOUL-06: 신논현(74.8, 25분)이 종로3가(80.6, 47분)·신림(76.2, 42분)보다 앞으로
        List<Passed> seoul06 = List.of(passed("S0", 80.6, 47), passed("S2", 76.2, 42), passed("S4", 74.8, 25));
        assertThat(RecommendationRules.rank(asPassed(seoul06))).extracting(x -> x.area().id())
                .containsExactly("S4", "S2", "S0");
        // 10점보다 크게 낮으면 아무리 가까워도 앞서지 않는다 (목적 적합도 우선 유지)
        List<Passed> far = List.of(passed("S0", 80, 45), passed("S2", 69, 10));
        assertThat(RecommendationRules.rank(asPassed(far))).extracting(x -> x.area().id())
                .containsExactly("S0", "S2");
        // 15분 미만으로만 짧으면 그대로
        List<Passed> small = List.of(passed("S0", 80, 40), passed("S2", 72, 26));
        assertThat(RecommendationRules.rank(asPassed(small))).extracting(x -> x.area().id())
                .containsExactly("S0", "S2");
    }

    @Test
    void d38_shortlistSizesKeepPurposeSlotsForSmallGroupsAndStayInBudget() {
        assertThat(RecommendationRules.shortlistSizes(2, 40)).containsExactly(8, 4);
        assertThat(RecommendationRules.shortlistSizes(3, 40)).containsExactly(8, 4);
        assertThat(RecommendationRules.shortlistSizes(4, 40)).containsExactly(7, 3);
        assertThat(RecommendationRules.shortlistSizes(5, 40)).containsExactly(6, 2);
        assertThat(RecommendationRules.shortlistSizes(8, 40)).containsExactly(4, 1);
        for (int n = 2; n <= 8; n++) {
            int[] s = RecommendationRules.shortlistSizes(n, 40);
            assertThat(n * (s[0] + s[1])).isLessThanOrEqualTo(40);
        }
    }

    @Test
    void d38_nearbyViewOrdersByFarthestPersonAndSkipsEmptyAreas() {
        // 송도 두 사람 식사: 연수(20) → 인천논현(26) → 인천대입구(26, 낮은 점수라 뒤) ... 가게가 거의 없는 곳(A<30)은 빠진다
        List<Passed> passed = List.of(passed("S0", 72.3, 40), passed("S2", 69.3, 32), passed("S4", 66.5, 20),
                passed("S6", 56.7, 26), passed("S5", 28.5, 19), passed("S7", 51.5, 26));
        assertThat(RecommendationRules.rankNearby(asPassed(passed))).extracting(x -> x.area().id())
                .containsExactly("S4", "S6", "S7");
    }

    @Test
    void d38_nearbyShortlistAddsClosestNotAlreadyPicked() {
        StationData data = city();
        var e0 = new RecommendationRules.Estimated(data.area("S0"), new double[] {40, 40}, 80);
        var e2 = new RecommendationRules.Estimated(data.area("S2"), new double[] {10, 12}, 35);
        var e4 = new RecommendationRules.Estimated(data.area("S4"), new double[] {15, 15}, 20);   // 상권 부족
        var e6 = new RecommendationRules.Estimated(data.area("S6"), new double[] {20, 18}, 50);
        var near = RecommendationRules.shortlistNearby(List.of(e0, e2, e4, e6), new int[] {60, 60}, 4, List.of(e0));
        assertThat(near).extracting(e -> e.area().id()).containsExactly("S2", "S6");
    }

    @Test
    void d18_busyStationsRemainDistinguishableAboveTheOldCaps() {
        var restaurant = Subpurpose.Metric.RESTAURANT;
        var diversity = Subpurpose.Metric.DIVERSITY;
        assertThat(restaurant.score(null)).isNull();
        assertThat(restaurant.score(0.0)).isZero();
        assertThat(restaurant.score(350.0)).isEqualTo(50.0);
        assertThat(restaurant.score(700.0)).isGreaterThan(restaurant.score(450.0)).isLessThan(100);
        assertThat(diversity.score(33.0)).isGreaterThan(diversity.score(30.0));

        StationData data = Fixtures.city(List.of(
                Fixtures.metrics(400, 20, 15, 30, 4, 15),
                Fixtures.metrics(800, 20, 15, 33, 4, 15)));
        double nearerScore = RecommendationRules.activityScore(data.area("S0"), Subpurpose.DINING_MEAL);
        double fartherScore = RecommendationRules.activityScore(data.area("S1"), Subpurpose.DINING_MEAL);
        var ranked = RecommendationRules.rank(List.of(
                new RecommendationRules.Passed<>(data.area("S0"), nearerScore, 20, "nearer"),
                new RecommendationRules.Passed<>(data.area("S1"), fartherScore, 35, "farther")));
        assertThat(ranked.getFirst().payload()).isEqualTo("farther");
    }

    @Test
    void e6_resultsAreAtLeastOneKilometerApart() {
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            m.add(Fixtures.metrics(300 + i, 15, 12, 10, 4, 15));
        }
        StationData data = Fixtures.city(m);
        RecommendationResult r = run(data, Fixtures.routes(4, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 60), p("나", "S7", 60));
        List<Card> cards = r.recommendations();
        for (int i = 0; i < cards.size(); i++) {
            for (int j = i + 1; j < cards.size(); j++) {
                assertThat(data.area(cards.get(i).candidateAreaId())
                        .distanceMeters(data.area(cards.get(j).candidateAreaId()))).isGreaterThanOrEqualTo(1000);
            }
        }
        assertThat(cards).hasSizeLessThanOrEqualTo(3);
    }

    @Test
    void e7_spreadNoteOnlyWhenRangeOver25Minutes() {
        RecommendationResult r = run(city(), Fixtures.routes(9, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 90), p("나", "S7", 90));
        assertThat(r.recommendations()).isNotEmpty();
        for (Card c : r.recommendations()) {
            int spread = c.travel().spreadMinutes();
            if (spread > 25) {
                assertThat(c.travel().spreadNote()).isNotBlank();
            } else {
                assertThat(c.travel().spreadNote()).isNull();
            }
        }
        assertThat(r.recommendations()).anySatisfy(c -> assertThat(c.travel().spreadMinutes()).isGreaterThan(25));
    }

    @Test
    void routeCallsStayWithinBudget() {
        RecommendationResult r = run(city(), Fixtures.routes(4, Map.of(), Map.of()), Subpurpose.DINING_MEAL,
                p("가", "S0", 60), p("나", "S7", 60), p("다", "S3", 60), p("라", "S5", 60), p("마", "S1", 60));
        assertThat(r.usage().routeCalls()).isLessThanOrEqualTo(40);
    }

    @Test
    void estimateModeMarksTravelEstimated() {
        RecommendationResult r = run(city(), null, Subpurpose.DINING_MEAL, p("가", "S0", 60), p("나", "S7", 60));
        assertThat(r.warnings()).extracting(RecommendationResult.Warning::code).contains("TRAVEL_ESTIMATED");
        assertThat(r.recommendations()).allSatisfy(c -> assertThat(c.travel().estimated()).isTrue());
    }

    @Test
    void d39_cardsCarryDistrictProfileOfTheirStation() {
        StationData base = city();
        var profile = new com.example.meetpoint.area.DistrictProfile("역6역 일대", "술집이 모여 있다. 술자리 모임이라면 고를 만하다.",
                List.of("술자리"));
        var data = new StationData(base.graph(), base.areas(), base.region(), base.dataAsOf(), base.analysisVersion(),
                Map.of("S6", profile));
        RecommendationResult r = run(data, null, Subpurpose.DINING_MEAL, p("가", "S0", 60), p("나", "S7", 60));
        List<Card> all = new ArrayList<>(r.recommendations());
        all.addAll(r.nearbyRecommendations());
        assertThat(all).isNotEmpty();
        all.forEach(c -> {
            if (c.candidateAreaId().equals("S6")) {
                assertThat(c.district().name()).isEqualTo("역6역 일대");
                assertThat(c.district().purposes()).containsExactly("술자리");
            } else {
                assertThat(c.district()).isNull();   // 연결된 상권이 없는 역은 비워 둔다
            }
        });
        assertThat(all).extracting(Card::candidateAreaId).contains("S6");
    }

    // --- E5 보조

    private record Passed(String id, double rank, int tmax) {
    }

    private static Passed passed(String id, double rank, int tmax) {
        return new Passed(id, rank, tmax);
    }

    private List<RecommendationRules.Passed<Object>> asPassed(List<Passed> in) {
        StationData data = city();
        return in.stream().map(x -> new RecommendationRules.Passed<Object>(data.area(x.id()), x.rank(), x.tmax(),
                null)).toList();
    }
}
