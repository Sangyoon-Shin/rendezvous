package com.example.meetpoint.purpose;

import java.util.List;

/**
 * 1단계에서 공개하는 상권 기반 세부 목적과 그 정책 (명세서 10.7, 정책 버전 p1-stage1).
 * 3단계에서 purpose_policy 테이블로 옮긴다. 가중치·기준값은 모두 [가설].
 *
 * <p>A 지표 원값은 역 반경 500m 기준 (명세서 21.2 1단계). 순위 Rank = A (wA = 100, wC = 0).
 */
public enum Subpurpose {

    SOCIAL_GENERAL("친목", "food_all_500m",
            List.of(w(Metric.FOOD_ALL, 0.5), w(Metric.DIVERSITY, 0.25), w(Metric.ACTIVITY, 0.25)),
            List.of(Benefit.MENU_CHOICE, Benefit.SECOND_ROUND, Benefit.CAFE_AFTER, Benefit.NEAR_EXIT,
                    Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.RESTAURANT, Visit.RESTAURANT, Visit.BAR, Visit.CAFE, Visit.RESTAURANT)),
    DINING_MEAL("식사", "restaurant_500m",
            List.of(w(Metric.RESTAURANT, 0.5), w(Metric.DIVERSITY, 0.3), w(Metric.ACTIVITY, 0.2)),
            List.of(Benefit.MENU_CHOICE, Benefit.CAFE_AFTER, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.RESTAURANT, Visit.RESTAURANT, Visit.RESTAURANT, Visit.RESTAURANT, Visit.CAFE)),
    DRINKING_GENERAL("술자리", "bar_500m",
            List.of(w(Metric.BAR, 0.5), w(Metric.RESTAURANT, 0.3), w(Metric.ACTIVITY, 0.2)),
            List.of(Benefit.SECOND_ROUND, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.BAR, Visit.BAR, Visit.BAR, Visit.RESTAURANT, Visit.BAR)),
    CAFE_TALK("카페·대화", "cafe_500m",
            List.of(w(Metric.CAFE, 0.7), w(Metric.ACTIVITY, 0.3)),
            List.of(Benefit.CAFE_STAY, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.CAFE, Visit.CAFE, Visit.CAFE, Visit.CAFE, Visit.CAFE));

    public static final String POLICY_VERSION = "p1-stage1";
    public static final String SCORING_VERSION = "s5";

    private final String label;
    private final String requiredMetric;
    private final List<Weighted> weights;
    private final List<Benefit> benefits;
    private final List<Visit> visitMix;

    Subpurpose(String label, String requiredMetric, List<Weighted> weights, List<Benefit> benefits,
               List<Visit> visitMix) {
        this.label = label;
        this.requiredMetric = requiredMetric;
        this.weights = weights;
        this.benefits = benefits;
        this.visitMix = visitMix;
    }

    public String label() {
        return label;
    }

    /** 목적 필수 조건: 이 지표 ≥ 1 (명세서 10.7). */
    public String requiredMetric() {
        return requiredMetric;
    }

    public List<Weighted> weights() {
        return weights;
    }

    /** 이점 문구 후보 (우선순위 순, 명세서 10.11). */
    public List<Benefit> benefits() {
        return benefits;
    }

    /** 방문 후보 5칸의 분류 구성. */
    public List<Visit> visitMix() {
        return visitMix;
    }

    private static Weighted w(Metric m, double weight) {
        return new Weighted(m, weight);
    }

    public record Weighted(Metric metric, double weight) {
    }

    /** A 지표와 고정 정규화 기준 (명세서 9.5, D-18). 점포 수는 기준값에서 50점이다. */
    public enum Metric {
        RESTAURANT("facility.count.restaurant", "반경 500m 음식점", "곳", "restaurant_500m", 350),
        BAR("facility.count.bar", "반경 500m 주점", "곳", "bar_500m", 50),
        CAFE("facility.count.cafe", "반경 500m 카페", "곳", "cafe_500m", 80),
        FOOD_ALL("facility.count.food_all", "반경 500m 음식점·주점·카페", "곳", "food_all_500m", 480),
        DIVERSITY("commercial.diversity", "반경 500m 음식점 업종 수", "가지", "restaurant_small_kinds_500m", 40),
        ACTIVITY("commercial.activity_pct", "수도권(서울·경기·인천) 역 중 상권 활성도 백분위", "%", "commercial_activity_pct", 0);

        private final String code;
        private final String label;
        private final String unit;
        private final String source;
        private final double target;

        Metric(String code, String label, String unit, String source, double target) {
            this.code = code;
            this.label = label;
            this.unit = unit;
            this.source = source;
            this.target = target;
        }

        public String code() {
            return code;
        }

        public String label() {
            return label;
        }

        public String unit() {
            return unit;
        }

        /** station_area_metric 의 지표 코드. */
        public String source() {
            return source;
        }

        /** 원값 → 0~100. 결측이면 null. */
        public Double score(Double raw) {
            if (raw == null) {
                return null;
            }
            double value = Math.max(0, raw);
            return switch (this) {
                case ACTIVITY -> Math.min(100, value);
                case DIVERSITY -> 100 * Math.min(1, value / target);
                default -> 100 * (value / (value + target));
            };
        }
    }

    public enum Benefit {
        MENU_CHOICE, CAFE_AFTER, SECOND_ROUND, NEAR_EXIT, ONE_RIDE_FOR_ALL, CAFE_STAY
    }

    /** 방문 후보 분류 (Kakao 장소 검색). */
    public enum Visit {
        RESTAURANT, BAR, CAFE
    }
}
