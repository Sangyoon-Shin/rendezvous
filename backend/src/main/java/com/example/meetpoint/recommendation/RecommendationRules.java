package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Metric;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 1단계 추천 규칙 (명세서 v2.5 8.1·8.4·10.0·10.8). 외부 호출이 없는 순수 계산만 둔다.
 * 수치는 모두 [가설]이며 22.9 응답으로 조정한다.
 */
public final class RecommendationRules {

    /** 그래프 시간(탑승·환승)에 더하는 첫 열차 대기 [가설]. 축소용 추정에만 쓴다. */
    public static final double WAIT_MINUTES = 3;
    /** 탐색 범위: 각자의 최대 이동시간 + 15분 (명세서 8.1). */
    public static final double SEARCH_SLACK_MINUTES = 15;
    public static final int MAX_SHORTLIST = 8;
    public static final double MIN_SPACING_METERS = 1000;   // 명세서 10.8
    public static final double TIE_POINTS = 5;              // 명세서 10.0
    public static final int MAX_RESULTS = 3;
    public static final int SPREAD_NOTE_MINUTES = 25;       // 명세서 10.0
    /** 공평함 감점 (D-34): 이동시간 차이(최장 − 최단)가 이 값까지는 감점 없음 [가설]. */
    public static final int SPREAD_FREE_MINUTES = 10;
    /** 공평함 감점 (D-34): 차이가 SPREAD_FREE_MINUTES 를 넘는 1분마다 Rank 에서 빼는 점수 [가설]. */
    public static final double SPREAD_PENALTY_PER_MINUTE = 1.0;

    private RecommendationRules() {
    }

    // ------------------------------------------------------------ 목적 적합도 A (명세서 10.4, 10.7)

    public static boolean meetsPurpose(StationArea a, Subpurpose p) {
        Double v = a.metric(p.requiredMetric());
        return v != null && v >= 1;
    }

    public static double activityScore(StationArea a, Subpurpose p) {
        double sum = 0;
        double weights = 0;
        for (Subpurpose.Weighted w : p.weights()) {
            Double s = w.metric().score(a.metric(w.metric().source()));
            if (s != null) {
                sum += w.weight() * s;
                weights += w.weight();
            }
        }
        return weights == 0 ? 0 : round1(sum / weights);
    }

    public static List<Metric> metrics(StationArea a, Subpurpose p) {
        List<Metric> out = new ArrayList<>();
        for (Subpurpose.Weighted w : p.weights()) {
            Double raw = a.metric(w.metric().source());
            Double s = w.metric().score(raw);
            out.add(new Metric(w.metric().code(), w.metric().label(), "A", raw, w.metric().unit(),
                    s == null ? null : round1(s), raw == null ? "MISSING" : "AVAILABLE", "DERIVED"));
        }
        return out;
    }

    // ------------------------------------------------------------ 이동시간 점수 (명세서 10.2)

    public static double travelScore(double minutes) {
        return 100 * Math.max(0, Math.min(1, (120 - minutes) / 90));
    }

    /** 축소용 추정 교통 점수: T 중 시간 항목만 (부담·선호는 실제 경로 전에는 알 수 없음). */
    public static double estimatedTransportScore(double[] minutes) {
        double max = 0;
        double sum = 0;
        for (double m : minutes) {
            max = Math.max(max, m);
            sum += m;
        }
        return (0.40 * travelScore(max) + 0.35 * travelScore(sum / minutes.length)) / 0.75;
    }

    // ------------------------------------------------------------ 축소 (명세서 8.4)

    /** @param estimates 참여자별 추정 이동시간 (분, 대기 포함) */
    public record Estimated(StationArea area, double[] estimates, double activity) {

        double maxOverage(int[] limits) {
            double worst = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < estimates.length; i++) {
                worst = Math.max(worst, estimates[i] - limits[i]);
            }
            return worst;
        }

        double shortlistScore() {
            return 0.6 * estimatedTransportScore(estimates) + 0.4 * activity;
        }
    }

    public static int shortlistSize(int participants, int routeBudget) {
        return Math.max(1, Math.min(MAX_SHORTLIST, routeBudget / participants));
    }

    /**
     * 각자의 제한 + 15분 안에 드는 후보를 축소 점수 순으로, 1km 간격을 두고 고른다.
     * 그런 후보가 없으면 제한을 가장 적게 넘는 후보를 골라 실제 시간으로 "가장 가까운 곳"을 알려준다 (명세서 3.5).
     */
    public static List<Estimated> shortlist(List<Estimated> all, int[] limits, int size) {
        List<Estimated> inRange = all.stream()
                .filter(e -> e.maxOverage(limits) <= SEARCH_SLACK_MINUTES)
                .sorted(Comparator.comparingDouble(Estimated::shortlistScore).reversed()
                        .thenComparing(e -> e.area().id()))
                .toList();
        List<Estimated> ordered = !inRange.isEmpty() ? inRange : all.stream()
                .sorted(Comparator.comparingDouble((Estimated e) -> e.maxOverage(limits))
                        .thenComparing(e -> e.area().id()))
                .toList();
        List<Estimated> picked = new ArrayList<>();
        for (Estimated e : ordered) {
            if (picked.size() >= size) {
                break;
            }
            if (picked.stream().allMatch(p -> p.area().distanceMeters(e.area()) >= MIN_SPACING_METERS)) {
                picked.add(e);
            }
        }
        return picked;
    }

    // ------------------------------------------------------------ 순위 (명세서 10.0, 10.8)

    /** 실제 경로로 모든 참여자의 제한을 통과한 후보. rank 는 {@link #fairRank} 를 거친 값. */
    public record Passed<T>(StationArea area, double rank, int maxMinutes, T payload) {
    }

    /**
     * 목적 적합도 A 에서 이동시간 차이 감점을 뺀 Rank (D-34, 점수 s5).
     * 차이가 10분을 넘는 1분마다 1점: 한 사람만 0분인 "누군가의 동네"가 동점 처리(최장 시간 우선)로 1위에 오르던 문제를 막는다.
     * 고정 시나리오 13건 시뮬레이션에서 1위 차이 평균 11.5 → 9.7분, 1위 목적 점수 −0.6점, 최장 시간 변화 없음.
     *
     * @param spreadMinutes 실제 경로 기준 가장 긴 사람 − 가장 짧은 사람 (분)
     */
    public static double fairRank(double activity, int spreadMinutes) {
        return round1(activity - SPREAD_PENALTY_PER_MINUTE * Math.max(0, spreadMinutes - SPREAD_FREE_MINUTES));
    }

    /**
     * Rank 순으로 최대 3곳. 남은 후보 중 1위와 5점 이내인 후보들 가운데 가장 먼 사람의 시간이 작은 쪽을 고른다.
     * 이미 고른 후보와 1km 안이면 건너뛴다.
     */
    public static <T> List<Passed<T>> rank(List<Passed<T>> passed) {
        List<Passed<T>> remaining = new ArrayList<>(passed);
        remaining.sort(Comparator.comparingDouble((Passed<T> p) -> -p.rank()).thenComparing(p -> p.area().id()));
        List<Passed<T>> out = new ArrayList<>();
        while (!remaining.isEmpty() && out.size() < MAX_RESULTS) {
            double top = remaining.get(0).rank();
            Passed<T> choice = remaining.stream()
                    .filter(p -> top - p.rank() <= TIE_POINTS)
                    .min(Comparator.comparingInt((Passed<T> p) -> p.maxMinutes())
                            .thenComparingDouble(p -> -p.rank())
                            .thenComparing(p -> p.area().id()))
                    .orElseThrow();
            remaining.remove(choice);
            if (out.stream().allMatch(o -> o.area().distanceMeters(choice.area()) >= MIN_SPACING_METERS)) {
                out.add(choice);
            }
        }
        return out;
    }

    static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
