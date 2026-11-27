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
    /**
     * 확연히 가까운 곳 우선 (D-37) [가설]: 목적 적합도 차이가 이 안이고 가장 먼 사람의 시간이 {@link #CLEAR_TIME_GAIN}분
     * 이상 짧으면, 5점 동점 구간 밖이라도 가까운 곳을 먼저 둔다.
     */
    public static final double NEAR_POINTS = 10;
    public static final int CLEAR_TIME_GAIN = 15;
    public static final int MAX_RESULTS = 3;
    /**
     * "가까운 곳" 보기 (D-38) [가설]: 축소 단계에 가까운 순 후보를 최대 4곳 더하고(호출 예산 안), 결과는 가장 먼 사람의
     * 시간이 짧은 순 3곳. 목적 적합도가 이보다 낮은 곳(가게가 거의 없는 역)은 넣지 않는다.
     */
    public static final int NEARBY_EXTRA = 4;
    public static final double NEARBY_MIN_ACTIVITY = 30;
    /** 축소 후보 총수 상한 (목적 위주 8 + 가까운 곳 4). */
    public static final int MAX_TOTAL_SHORTLIST = MAX_SHORTLIST + NEARBY_EXTRA;
    public static final int SPREAD_NOTE_MINUTES = 25;       // 명세서 10.0
    /** 공평함 감점 (D-51): 이동시간 차이(최장 − 최단)가 이 값까지는 감점 없음 [가설]. */
    public static final int SPREAD_FREE_MINUTES = 10;
    /** 공평함 감점 (D-51): 차이가 SPREAD_FREE_MINUTES 를 넘는 1분마다 Rank 에서 빼는 점수 [가설]. */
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

        double maxEstimate() {
            double max = 0;
            for (double m : estimates) {
                max = Math.max(max, m);
            }
            return max;
        }

        double sumEstimate() {
            double sum = 0;
            for (double m : estimates) {
                sum += m;
            }
            return sum;
        }
    }

    /** 목적 위주 축소 후보 수만 (비교 버전·이전 계산용). */
    public static int shortlistSize(int participants, int routeBudget) {
        return Math.max(1, Math.min(MAX_SHORTLIST, routeBudget / participants));
    }

    /**
     * 축소 후보 수 (D-38): {목적 위주, 가까운 곳 추가}. 합은 min(12, 첫 조회 예산 ÷ 참여자 수).
     * 2~3명은 8 + 4, 인원이 많아 예산이 모자라면 가까운 곳에 1/3 (최소 1)을 남기고 나머지를 목적 위주로.
     */
    public static int[] shortlistSizes(int participants, int routeBudget) {
        int total = Math.max(1, Math.min(MAX_TOTAL_SHORTLIST, routeBudget / participants));
        if (total == 1) {
            return new int[] {1, 0};
        }
        int nearby = total >= MAX_TOTAL_SHORTLIST ? NEARBY_EXTRA : Math.max(1, total / 3);
        return new int[] {total - nearby, nearby};
    }

    /**
     * 가까운 순 축소 후보 (D-38): 각자의 제한 + 15분 안, 목적 적합도 ≥ 30, 이미 고른 후보가 아닌 곳을
     * 추정 t_max → 추정 합 순으로, 이미 고른 후보들과 1km 간격을 두고.
     */
    public static List<Estimated> shortlistNearby(List<Estimated> all, int[] limits, int size, List<Estimated> already) {
        List<Estimated> picked = new ArrayList<>(already);
        List<Estimated> out = new ArrayList<>();
        List<Estimated> ordered = all.stream()
                .filter(e -> e.maxOverage(limits) <= SEARCH_SLACK_MINUTES && e.activity() >= NEARBY_MIN_ACTIVITY)
                .filter(e -> !already.contains(e))
                .sorted(Comparator.comparingDouble(Estimated::maxEstimate).thenComparingDouble(Estimated::sumEstimate)
                        .thenComparing(e -> -e.activity()).thenComparing(e -> e.area().id()))
                .toList();
        for (Estimated e : ordered) {
            if (out.size() >= size) {
                break;
            }
            if (picked.stream().allMatch(p -> p.area().distanceMeters(e.area()) >= MIN_SPACING_METERS)) {
                picked.add(e);
                out.add(e);
            }
        }
        return out;
    }

    /**
     * "가까운 곳" 3곳 (D-38): 제한을 통과한 후보 중 목적 적합도 ≥ 30 인 곳을 실제 t_max → 목적 적합도 순으로, 1km 간격.
     */
    public static <T> List<Passed<T>> rankNearby(List<Passed<T>> passed) {
        List<Passed<T>> ordered = passed.stream().filter(p -> p.rank() >= NEARBY_MIN_ACTIVITY)
                .sorted(Comparator.comparingInt((Passed<T> p) -> p.maxMinutes()).thenComparingDouble(p -> -p.rank())
                        .thenComparing(p -> p.area().id()))
                .toList();
        List<Passed<T>> out = new ArrayList<>();
        for (Passed<T> p : ordered) {
            if (out.size() >= MAX_RESULTS) {
                break;
            }
            if (out.stream().allMatch(o -> o.area().distanceMeters(p.area()) >= MIN_SPACING_METERS)) {
                out.add(p);
            }
        }
        return out;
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
     * 목적 적합도 A 에서 이동시간 차이 감점을 뺀 Rank (D-51, 점수 s5).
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
     * 그보다 목적 적합도가 10점 안으로 낮아도 가장 먼 사람이 15분 이상 덜 걸리는 곳이 있으면 그곳을 먼저 둔다 (D-37).
     * 이미 고른 후보와 1km 안이면 건너뛴다.
     */
    public static <T> List<Passed<T>> rank(List<Passed<T>> passed) {
        List<Passed<T>> remaining = new ArrayList<>(passed);
        remaining.sort(Comparator.comparingDouble((Passed<T> p) -> -p.rank()).thenComparing(p -> p.area().id()));
        List<Passed<T>> out = new ArrayList<>();
        Comparator<Passed<T>> closerFirst = Comparator.comparingInt((Passed<T> p) -> p.maxMinutes())
                .thenComparingDouble(p -> -p.rank())
                .thenComparing(p -> p.area().id());
        while (!remaining.isEmpty() && out.size() < MAX_RESULTS) {
            double top = remaining.get(0).rank();
            Passed<T> tie = remaining.stream().filter(p -> top - p.rank() <= TIE_POINTS).min(closerFirst).orElseThrow();
            Passed<T> choice = remaining.stream()
                    .filter(p -> top - p.rank() <= NEAR_POINTS && p.maxMinutes() <= tie.maxMinutes() - CLEAR_TIME_GAIN)
                    .min(closerFirst)
                    .orElse(tie);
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
