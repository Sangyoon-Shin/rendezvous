package com.example.meetpoint.purpose;

import java.util.List;

/**
 * 1단계에서 공개하는 세부 목적과 그 정책 (명세서 10.7). 상권 기반 4개(p1-stage1) + 여가 업소 기반 4개(D-58, p2).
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
            // 12-21 상윤: 식사 모임 목록에는 음식점만 (예전: 음식점 4 + 식사 뒤 카페 1 — 카페가 끼어 보였다)
            List.of(Benefit.MENU_CHOICE, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.RESTAURANT, Visit.RESTAURANT, Visit.RESTAURANT, Visit.RESTAURANT, Visit.RESTAURANT)),
    DRINKING_GENERAL("술자리", "bar_500m",
            List.of(w(Metric.BAR, 0.5), w(Metric.RESTAURANT, 0.3), w(Metric.ACTIVITY, 0.2)),
            List.of(Benefit.SECOND_ROUND, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.BAR, Visit.BAR, Visit.BAR, Visit.RESTAURANT, Visit.BAR)),
    CAFE_TALK("카페, 대화", "cafe_500m",
            List.of(w(Metric.CAFE, 0.7), w(Metric.ACTIVITY, 0.3)),
            List.of(Benefit.CAFE_STAY, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.CAFE, Visit.CAFE, Visit.CAFE, Visit.CAFE, Visit.CAFE)),

    // ---- 여가 업소 기반 (D-58). 상가정보 예술·스포츠 업종을 역 반경으로 센다. 방문 후보 분류는 목적당 3가지 이하
    //      (장소 검색 예산: 카드 3장 × 3 = 9회, PLACE_CALLS_PER_JOB)
    HOBBY_KARAOKE("노래방, 놀거리", "karaoke_500m",
            List.of(w(Metric.KARAOKE, 0.5), w(Metric.PC_GAME, 0.15), w(Metric.FOOD_ALL, 0.15), w(Metric.ACTIVITY, 0.2)),
            List.of(Benefit.KARAOKE_CHOICE, Benefit.SECOND_ROUND, Benefit.NEAR_EXIT, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.KARAOKE, Visit.KARAOKE, Visit.KARAOKE, Visit.RESTAURANT, Visit.BAR)),
    STUDY_GROUP("스터디, 회의", "study_500m",
            List.of(w(Metric.STUDY, 0.6), w(Metric.CAFE, 0.4)),
            List.of(Benefit.STUDY_CHOICE, Benefit.CAFE_STAY, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.STUDY, Visit.STUDY, Visit.STUDY, Visit.CAFE, Visit.CAFE)),
    SPORTS_INDOOR("실내 스포츠", "sports_500m",
            List.of(w(Metric.SPORTS, 0.5), w(Metric.SPORTS_KINDS, 0.3), w(Metric.FOOD_ALL, 0.2)),
            List.of(Benefit.SPORTS_CHOICE, Benefit.MENU_CHOICE, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.BILLIARDS, Visit.BOWLING, Visit.BILLIARDS, Visit.BOWLING, Visit.RESTAURANT)),
    HOBBY_BOARDGAME("보드게임, 방탈출", "boardgame_500m",
            List.of(w(Metric.BOARDGAME, 0.6), w(Metric.CAFE, 0.2), w(Metric.ACTIVITY, 0.2)),
            List.of(Benefit.GAME_CHOICE, Benefit.CAFE_STAY, Benefit.ONE_RIDE_FOR_ALL),
            List.of(Visit.BOARDGAME, Visit.ESCAPE, Visit.BOARDGAME, Visit.ESCAPE, Visit.CAFE));

    public static final String POLICY_VERSION = "p2-leisure";
    public static final String SCORING_VERSION = "s7";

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
        FOOD_ALL("facility.count.food_all", "반경 500m 음식점, 주점, 카페", "곳", "food_all_500m", 480),
        DIVERSITY("commercial.diversity", "반경 500m 음식점 업종 수", "가지", "restaurant_small_kinds_500m", 40),
        ACTIVITY("commercial.activity_pct", "수도권 역 중 상권 활성도 백분위", "%", "commercial_activity_pct", 0),
        // 여가 업소 (D-58). 기준값은 수도권 638역 분포의 75~90% 사이 [가설]
        KARAOKE("facility.count.karaoke", "반경 500m 노래방", "곳", "karaoke_500m", 15),
        PC_GAME("facility.count.pc_game", "반경 500m PC방, 게임장", "곳", "pc_game_500m", 6),
        STUDY("facility.count.study", "반경 500m 스터디카페, 독서실", "곳", "study_500m", 6),
        SPORTS("facility.count.sports", "반경 500m 볼링, 당구, 탁구, 골프연습장 등", "곳", "sports_500m", 10),
        SPORTS_KINDS("facility.kinds.sports", "반경 500m 실내 스포츠 종류 수", "가지", "sports_kinds_500m", 4),
        BOARDGAME("facility.count.boardgame", "반경 500m 보드게임카페, 방탈출", "곳", "boardgame_500m", 3);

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
                case DIVERSITY, SPORTS_KINDS -> 100 * Math.min(1, value / target);
                default -> 100 * (value / (value + target));
            };
        }
    }

    public enum Benefit {
        MENU_CHOICE, CAFE_AFTER, SECOND_ROUND, NEAR_EXIT, ONE_RIDE_FOR_ALL, CAFE_STAY,
        // 여가 목적 (D-58): 도보 5분 안 해당 업소가 많을 때 "○○ 선택지가 많아요"
        KARAOKE_CHOICE, STUDY_CHOICE, SPORTS_CHOICE, GAME_CHOICE
    }

    /** 방문 후보 분류 (Kakao 장소 검색). 음식 3종은 카테고리 검색, 여가는 키워드 검색 (D-58). */
    public enum Visit {
        RESTAURANT, BAR, CAFE, KARAOKE, STUDY, BILLIARDS, BOWLING, BOARDGAME, ESCAPE
    }
}
