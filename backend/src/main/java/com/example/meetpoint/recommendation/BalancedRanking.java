package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.recommendation.RecommendationRules.Passed;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/** 제한을 통과한 후보만 비교한다. 시간은 참여자 순서로 보존한다. */
final class BalancedRanking {
    private BalancedRanking() {}

    /**
     * 3~5번째 자리(평균 시간 · 시간 차이 · 목적 우선)에 들 수 있는 목적 점수 하한 (D-85 보정).
     * 시간 하나만 좋고 상권이 약한 곳(예: 부평 · 홍대입구에서 개봉 34점)이 들어오지 않게 한다.
     */
    static final double SLOT_MIN_FIT = 50;
    /**
     * 3~5번째 자리 후보는 남은 후보 중 가장 높은 종합 점수에서 이만큼 안에 있어야 한다.
     * 한 기준만 1등이고 종합으로는 한참 뒤인 곳 대신, 모두에게 무난한 곳(예: 영등포)이 남게 한다.
     */
    static final double SLOT_SCORE_MARGIN = 5;

    /**
     * 모든 참여자가 최소한 이만큼은 이동하는 곳만 추천한다 (분). 한 사람 집 앞(예: 홍대입구 45분/0분)을 막는 안전장치이고,
     * 그 밖의 불공평은 점수의 시간 차이 항목(25)과 3~5번째 자리의 종합 점수 차이 조건이 거른다.
     * 이런 후보만 남으면 빈 결과 대신 기존대로 고른다.
     */
    static final int MIN_TRAVEL_MINUTES = 5;

    static boolean tooClose(Option<?> o) {
        return Arrays.stream(o.minutes()).anyMatch(m -> m < MIN_TRAVEL_MINUTES);
    }

    record Option<T>(Passed<T> candidate, int[] minutes, double average, int spread, double score) {
        boolean dominates(Option<T> other) {
            if (candidate.rank() < other.candidate.rank()) return false;
            boolean better = candidate.rank() > other.candidate.rank();
            for (int i = 0; i < minutes.length; i++) {
                if (minutes[i] > other.minutes[i]) return false;
                better |= minutes[i] < other.minutes[i];
            }
            return better;
        }
    }

    static <T> Option<T> option(Passed<T> p, int[] minutes, int scale) {
        var stats = Arrays.stream(minutes).summaryStatistics();
        int gap = stats.getMax() - stats.getMin();
        // 목적 50 + 평균 시간 25 + 시간 차이 25 (12-21 사용자 결정: 60 · 25 · 15 에서 공평성 비중을 올림)
        double score = .50 * p.rank() + 25 * (1 - stats.getAverage() / scale)
                + 25 * (1 - (double) gap / scale);
        return new Option<>(p, minutes, stats.getAverage(), gap, score);
    }

    static <T> List<Passed<T>> select(List<Passed<T>> passed, Function<T, int[]> times,
                                      int scale, StationData data) {
        List<Option<T>> all = passed.stream().map(p -> option(p, times.apply(p.payload()), scale)).toList();
        Comparator<Option<T>> balance = Comparator.comparingDouble(Option<T>::score).reversed()
                .thenComparingInt(o -> o.candidate.maxMinutes()).thenComparing(o -> o.candidate.area().id());
        var pool = all.stream().filter(o -> o.candidate.rank() >= RecommendationRules.NEARBY_MIN_ACTIVITY)
                .filter(o -> all.stream().noneMatch(q -> q.dominates(o))).sorted(balance).toList();
        var even = pool.stream().filter(o -> !tooClose(o)).toList();
        if (!even.isEmpty()) pool = even;
        List<Passed<T>> picks = new ArrayList<>();
        if (pool.isEmpty()) return picks;
        int fastest = pool.stream().mapToInt(o -> o.candidate.maxMinutes()).min().orElseThrow();
        List<Comparator<Option<T>>> criteria = List.of(balance, balance,
                Comparator.comparingDouble(Option<T>::average), Comparator.comparingInt(Option<T>::spread),
                Comparator.comparingDouble((Option<T> o) -> o.candidate.rank()).reversed());
        for (var criterion : criteria) {
            var available = pool.stream().filter(o -> picks.stream().noneMatch(p -> {
                var a = p.area();
                var b = o.candidate.area();
                var district = data.profile(a.id());
                return a.distanceMeters(b) < RecommendationRules.MIN_SPACING_METERS
                        || (district != null && data.profile(b.id()) != null
                        && district.name().equals(data.profile(b.id()).name()));
            })).toList();
            if (available.isEmpty()) break;
            // 차이만 줄이려고 전원이 오래 이동하는 후보를 우대하지 않는다.
            boolean fairness = picks.size() == 3;
            var eligible = available.stream().filter(o -> !fairness || o.candidate.maxMinutes() <= fastest + 10);
            Option<T> fallback = available.getFirst();
            if (picks.size() >= 2) {
                // 3~5번째: 목적 하한과 종합 점수 차이 안의 후보에서만 기준을 적용한다.
                // 그런 후보가 없으면 하한을 넘는 후보 중 종합 점수 다음 순서, 그것도 없으면 여기서 멈춘다.
                double best = available.getFirst().score;
                eligible = eligible.filter(o -> o.candidate.rank() >= SLOT_MIN_FIT && o.score >= best - SLOT_SCORE_MARGIN);
                fallback = available.stream().filter(o -> o.candidate.rank() >= SLOT_MIN_FIT).findFirst().orElse(null);
            }
            var choice = eligible.min(criterion.thenComparing(balance)).orElse(fallback);
            if (choice == null) break;
            var p = choice.candidate;
            picks.add(new Passed<>(p.area(), choice.score, p.maxMinutes(), p.payload()));
        }
        return picks;
    }
}
