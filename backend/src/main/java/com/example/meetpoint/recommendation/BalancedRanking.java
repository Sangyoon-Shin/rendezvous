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
        double score = .60 * p.rank() + 25 * (1 - stats.getAverage() / scale)
                + 15 * (1 - (double) gap / scale);
        return new Option<>(p, minutes, stats.getAverage(), gap, score);
    }

    static <T> List<Passed<T>> select(List<Passed<T>> passed, Function<T, int[]> times,
                                      int scale, StationData data) {
        List<Option<T>> all = passed.stream().map(p -> option(p, times.apply(p.payload()), scale)).toList();
        Comparator<Option<T>> balance = Comparator.comparingDouble(Option<T>::score).reversed()
                .thenComparingInt(o -> o.candidate.maxMinutes()).thenComparing(o -> o.candidate.area().id());
        var pool = all.stream().filter(o -> o.candidate.rank() >= RecommendationRules.NEARBY_MIN_ACTIVITY)
                .filter(o -> all.stream().noneMatch(q -> q.dominates(o))).sorted(balance).toList();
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
            var choice = available.stream().filter(o -> !fairness || o.candidate.maxMinutes() <= fastest + 10)
                    .min(criterion.thenComparing(balance)).orElse(available.getFirst());
            var p = choice.candidate;
            picks.add(new Passed<>(p.area(), choice.score, p.maxMinutes(), p.payload()));
        }
        return picks;
    }
}
