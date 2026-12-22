package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.location.PlaceSearchClient.Place;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.purpose.Subpurpose.Benefit;
import com.example.meetpoint.purpose.Subpurpose.Visit;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * "이곳을 선택하면" 이점 문구 (명세서 10.11). 템플릿으로만 만들고 LLM 은 쓰지 않는다.
 *
 * <ol>
 *   <li>절대 조건과 후보 간 비교 조건(결과에 함께 나온 다른 후보 대비)을 모두 만족할 때만 붙인다.</li>
 *   <li>카드당 최대 2개, 없으면 비운다.</li>
 *   <li>근거 수치(basis)는 항상, 근거 장소가 필요한 문구는 실제 방문 후보 안의 장소가 있어야 한다. 없으면 버린다.</li>
 *   <li>직선거리 기반 추정 값은 "약"을 붙인다. 예약·영업시간 같은 미확인 정보는 쓰지 않는다.</li>
 * </ol>
 */
public final class BenefitEvaluator {

    public static final double FIVE_MIN_METERS = 5 * 75 / 1.3;   // 도보 5분 ≈ 288m (명세서 4.3)
    static final double MORE_RATIO = 1.25;                       // "다른 후보보다 25% 이상 많음"
    static final double SHORTER_MINUTES = 2;                     // "다른 후보보다 2분 이상 짧음"
    static final int MAX_BENEFITS = 2;

    /** @param transfers 참여자별 환승 수, transfersEstimated 는 추정 모드 여부 */
    public record CardInput(StationArea area, int[] transfers, boolean transfersEstimated,
                            Map<Visit, List<Place>> places) {

        int maxTransfers() {
            int m = 0;
            for (int t : transfers) {
                m = Math.max(m, t);
            }
            return m;
        }
    }

    /** @param evidence 근거 장소 (방문 후보 앞쪽에 넣는다) */
    public record Result(List<RecommendationResult.Benefit> benefits, List<Place> evidence, List<String> missing) {
    }

    private BenefitEvaluator() {
    }

    public static List<Result> evaluate(List<CardInput> cards, Subpurpose purpose) {
        List<Result> out = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            CardInput card = cards.get(i);
            List<CardInput> others = new ArrayList<>(cards);
            others.remove(i);
            List<RecommendationResult.Benefit> benefits = new ArrayList<>();
            List<Place> evidence = new ArrayList<>();
            Set<String> used = new HashSet<>();
            List<String> missing = new ArrayList<>();
            for (Benefit b : purpose.benefits()) {
                if (benefits.size() >= MAX_BENEFITS) {
                    break;
                }
                Candidate c = candidate(b, card, others);
                if (c == null) {
                    continue;
                }
                List<Place> places = c.evidence(card, benefits.isEmpty() ? 3 : 2, used);
                if (c.needsPlaces && places.isEmpty()) {
                    missing.add(b.name());
                    continue;
                }
                places.forEach(p -> used.add(p.id()));
                evidence.addAll(places);
                benefits.add(new RecommendationResult.Benefit(b.name(), c.text, c.detail,
                        new RecommendationResult.Basis(c.metric, c.value, c.unit, c.comparedTo, c.quality),
                        places.stream().map(Place::id).toList()));
            }
            out.add(new Result(benefits, evidence, missing));
        }
        return out;
    }

    /** 모든 카드에 이점 문구가 없을 때의 공통 요약 (명세서 3.5). 카드가 1곳이면 쓰지 않는다. */
    public static String commonSummary(List<Result> results) {
        if (results.size() < 2 || results.stream().anyMatch(r -> !r.benefits().isEmpty())) {
            return null;
        }
        return "후보 " + results.size() + "곳 사이에 뚜렷한 차이가 없어요. 각자 이동시간을 보고 편한 곳으로 고르셔도 돼요.";
    }

    // ------------------------------------------------------------ 문구별 조건

    private static final class Candidate {
        String text;
        String detail;
        String metric;
        double value;
        String unit;
        Double comparedTo;
        String quality = "ESTIMATED";
        boolean needsPlaces;
        Visit placeKind;
        double placeRadius;
        boolean distinctCategory;
        boolean nearestOnly;

        List<Place> evidence(CardInput card, int limit, Set<String> used) {
            if (!needsPlaces) {
                return List.of();
            }
            List<Place> pool = card.places().getOrDefault(placeKind, List.of()).stream()
                    .filter(p -> p.distanceMeters() <= placeRadius && !used.contains(p.id()))
                    .toList();
            if (nearestOnly) {
                return pool.stream().min(Comparator.comparingDouble(Place::distanceMeters)).stream().toList();
            }
            List<Place> out = new ArrayList<>();
            Set<String> categories = new HashSet<>();
            for (Place p : pool) {
                if (out.size() >= limit) {
                    break;
                }
                if (!distinctCategory || categories.add(p.category())) {
                    out.add(p);
                }
            }
            return out;
        }
    }

    private static Candidate candidate(Benefit b, CardInput card, List<CardInput> others) {
        return switch (b) {
            case MENU_CHOICE -> more(card, others, "menu_small_kinds_5min", 12, c -> {
                c.text = "메뉴를 현장에서 고르기 좋아요";
                c.detail = "도보 약 5분 안 음식점 업종 " + fmt(c.value) + "가지";
                c.unit = "가지";
                places(c, Visit.RESTAURANT, FIVE_MIN_METERS);
                c.distinctCategory = true;
            });
            case CAFE_AFTER -> more(card, others, "cafes_near_food_cluster_5min", 10, c -> {
                c.text = "식사 후 가까운 카페로 옮기기 편해요";
                c.detail = "음식점이 모인 곳에서 도보 약 5분 안 카페 " + fmt(c.value) + "곳";
                c.unit = "곳";
                places(c, Visit.CAFE, 500);
                c.nearestOnly = true;
            });
            case SECOND_ROUND -> more(card, others, "bars_near_food_cluster_5min", 20, c -> {
                c.text = "2차로 옮길 곳이 많아요";
                c.detail = "음식점이 모인 곳에서 도보 약 5분 안 주점 " + fmt(c.value) + "곳";
                c.unit = "곳";
                places(c, Visit.BAR, 500);
            });
            case CAFE_STAY -> more(card, others, "cafes_5min", 25, c -> {
                c.text = "오래 이야기할 카페 선택지가 넓어요";
                c.detail = "도보 약 5분 안 카페 " + fmt(c.value) + "곳";
                c.unit = "곳";
                places(c, Visit.CAFE, FIVE_MIN_METERS);
            });
            case NEAR_EXIT -> nearExit(card, others);
            case ONE_RIDE_FOR_ALL -> oneRide(card, others);
            // 여가 목적 (D-58). 기준값은 수도권 638역 도보 5분 분포의 75~90% [가설]
            case KARAOKE_CHOICE -> choice(card, others, "karaoke_5min", 10, "노래방", Visit.KARAOKE);
            case STUDY_CHOICE -> choice(card, others, "study_5min", 5, "스터디카페", Visit.STUDY);
            case SPORTS_CHOICE -> choice(card, others, "sports_5min", 8, "볼링, 당구, 탁구장", Visit.BILLIARDS);
            case GAME_CHOICE -> choice(card, others, "boardgame_5min", 3, "보드게임카페, 방탈출", Visit.BOARDGAME);
        };
    }

    /** "○○ 선택지가 많아요": 도보 5분 안 해당 업소가 기준 이상이고 다른 후보보다 25% 이상 많을 때. */
    private static Candidate choice(CardInput card, List<CardInput> others, String metric, double threshold,
                                    String what, Visit evidenceKind) {
        return more(card, others, metric, threshold, c -> {
            c.text = what + " 선택지가 많아요";
            c.detail = "도보 약 5분 안 " + what + " " + fmt(c.value) + "곳";
            c.unit = "곳";
            places(c, evidenceKind, FIVE_MIN_METERS);
        });
    }

    private static void places(Candidate c, Visit kind, double radius) {
        c.needsPlaces = true;
        c.placeKind = kind;
        c.placeRadius = radius;
    }

    /** 절대 기준 이상이고, 다른 후보 모두보다 25% 이상 많을 때. */
    private static Candidate more(CardInput card, List<CardInput> others, String metric, double threshold,
                                  java.util.function.Consumer<Candidate> fill) {
        Double v = card.area().metric(metric);
        if (v == null || v < threshold) {
            return null;
        }
        Double best = bestOther(others, o -> o.area().metric(metric), true);
        if (best != null && v < MORE_RATIO * best) {
            return null;
        }
        Candidate c = new Candidate();
        c.metric = metric;
        c.value = v;
        c.comparedTo = best;
        fill.accept(c);
        return c;
    }

    private static Candidate nearExit(CardInput card, List<CardInput> others) {
        Double v = card.area().metric("walk_to_food_cluster_min");
        if (v == null || v > 3) {
            return null;
        }
        Double best = bestOther(others, o -> o.area().metric("walk_to_food_cluster_min"), false);
        if (best != null && v > best - SHORTER_MINUTES) {
            return null;
        }
        Candidate c = new Candidate();
        c.metric = "walk_to_food_cluster_min";
        c.value = v;
        c.comparedTo = best;
        c.unit = "분";
        c.text = "역에서 내려 바로 모일 수 있어요";
        c.detail = "역에서 음식점이 모인 곳까지 도보 약 " + fmt(Math.max(1, Math.round(v))) + "분";
        return c;
    }

    private static Candidate oneRide(CardInput card, List<CardInput> others) {
        if (card.maxTransfers() != 0) {
            return null;
        }
        Integer bestOther = others.stream().map(CardInput::maxTransfers).min(Integer::compare).orElse(null);
        if (bestOther != null && bestOther == 0) {
            return null;
        }
        Candidate c = new Candidate();
        c.metric = "transit.max_transfers";
        c.value = 0;
        c.comparedTo = bestOther == null ? null : bestOther.doubleValue();
        c.unit = "회";
        c.quality = card.transfersEstimated() ? "ESTIMATED" : "VERIFIED";
        c.text = "모두 갈아타지 않고 올 수 있어요";
        c.detail = card.transfersEstimated() ? "참여자 모두 환승 없음 (추정)" : "참여자 모두 환승 0회";
        return c;
    }

    /** 다른 후보 값 중 가장 강한 값 (많을수록 좋으면 최댓값, 적을수록 좋으면 최솟값). 값이 없는 후보는 0/무한으로 본다. */
    private static Double bestOther(List<CardInput> others, Function<CardInput, Double> value, boolean higherBetter) {
        if (others.isEmpty()) {
            return null;
        }
        double best = higherBetter ? 0 : Double.POSITIVE_INFINITY;
        for (CardInput o : others) {
            Double v = value.apply(o);
            if (v != null) {
                best = higherBetter ? Math.max(best, v) : Math.min(best, v);
            }
        }
        return Double.isInfinite(best) ? null : best;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
