package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.DistrictProfile;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.RecommendationRules.Estimated;
import com.example.meetpoint.recommendation.RecommendationRules.Passed;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class BalancedRankingTest {
    final StationData data = Fixtures.city(Collections.nCopies(12, Fixtures.metrics(600, 25, 15, 15, 4, 15)));

    private Passed<int[]> candidate(int id, double score, int... times) {
        return new Passed<>(data.area("S" + id), score, Arrays.stream(times).max().orElseThrow(), times);
    }

    @Test
    void preventsRewardForUnnecessaryTravel() {
        var better = candidate(1, 79.4, 23, 10);
        var worse = candidate(2, 78.9, 23, 19);
        assertThat(BalancedRanking.select(List.of(worse, better), t -> t, 45, data))
                .extracting(p -> p.area().id()).containsExactly("S1");
    }

    @Test
    void prioritizesFeasibleBeforeSpacingAndBudget() {
        var good = new Estimated(data.area("S1"), new double[]{44, 42}, 60);
        var bad = new Estimated(data.area("S2"), new double[]{47, 35}, 95);
        assertThat(RecommendationRules.shortlist(List.of(bad, good), new int[]{45,45}, 1)).containsExactly(good);
    }

    @Test
    void keepsDifferentDistrictsAndRejectsWeakOptions() {
        var district = new DistrictProfile("같은 상권", "", List.of());
        var city = new StationData(data.graph(), data.areas(), data.region(), data.dataAsOf(),
                data.analysisVersion(), Map.of("S1", district, "S2", district));
        var options = List.of(candidate(1, 69.4, 27, 19), candidate(2, 75, 10, 32), candidate(3, 20, 5, 5));
        var picks = BalancedRanking.select(options, t -> t, 45, city);
        assertThat(picks).hasSize(1);
        assertThat(picks.getFirst().area().id()).isEqualTo("S1");
        assertThat(picks.getFirst().rank()).isBetween(66.19, 66.20);
    }

    /** 부평 · 홍대입구 술자리(12-21) 추정 시간 · 목적 점수로 만든 사례. 개봉 같은 약한 상권 대신 영등포가 3번째에 든다. */
    @Test
    void laterSlotsNeedFitAndCloseOverallScore() {
        var bucheon = candidate(1, 78.2, 10, 31);
        var sillim = candidate(2, 76.1, 37, 19);
        var gaebong = candidate(3, 34.3, 19, 22);
        var yeongdeungpo = candidate(4, 66.4, 27, 18);
        var hongdae = candidate(5, 78.7, 36, 0);
        var oryu = candidate(6, 44.6, 17, 24);
        var picks = BalancedRanking.select(List.of(bucheon, sillim, gaebong, yeongdeungpo, hongdae, oryu),
                t -> t, 45, data);
        // 신림은 홍대입구보다 두 사람 모두 느리고 목적 점수도 낮아 먼저 빠진다(기존 규칙).
        // 홍대입구(36분/0분)는 차이 36분 > 45분의 절반이라 치우친 후보로 빠진다.
        // 1 · 2: 종합 점수 부천 · 영등포, 3~5: 목적 하한 50 을 넘는 후보가 남지 않아 멈춤
        // (예전에는 개봉 · 오류동이 들어왔다)
        assertThat(picks).extracting(p -> p.area().id()).containsExactly("S1", "S4");
    }

    @Test
    void keepsSkewedOptionsWhenNothingElseIsLeft() {
        var picks = BalancedRanking.select(List.of(candidate(1, 80, 40, 2)), t -> t, 45, data);
        assertThat(picks).extracting(p -> p.area().id()).containsExactly("S1");
    }

    @Test
    void fiveCardsShareBudgetAndAreRecorded() {
        var service = new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "estimate", 40, 5));
        var request = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL, List.of(
                new Participant("가", "S0", 45, null, null), new Participant("나", "S11", 45, null, null)));
        var saved = new HashMap<String, Integer>();
        var result = service.recommend(request, data, null, false, new RecommendationProgress() {
            public void candidates(List<CandidateOutcome> outcomes) {
                for (var c : outcomes) if (c.balancedRank() != null) saved.put(c.stationGroupId(), c.balancedRank());
            }
        });
        assertThat(result.balancedRecommendations()).hasSize(5).allSatisfy(c -> {
            assertThat(saved.get(c.candidateAreaId())).isEqualTo(c.rank());
            assertThat(c.travel().allWithinLimits()).isTrue();
        });
        assertThat(result.usage().placeSearchCalls()).isLessThanOrEqualTo(24);
        assertThat(result.recommendations()).hasSize(3);
        assertThat(result.nearbyRecommendations()).hasSize(3);
        assertThat(service.recommend(request, data, null, true).balancedRecommendations()).isNull();
    }
}
