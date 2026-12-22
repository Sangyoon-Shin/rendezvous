package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.RecommendationResult.PurposeFitView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * 카드의 "모임 목적과 맞는 정도" (D-41). 순위에 쓴 목적 점수 A 와 그 지표만으로 만든 규칙 문장이다 (LLM 안 씀).
 *
 * <ul>
 *   <li>정도: 추천 범위 역 중 A 상위 {@link #GOOD_TOP}% 이내 GOOD("잘 맞아요"), {@link #OK_TOP}% 이내 OK("무난해요"),
 *       그 밖은 WEAK("조금 아쉬워요"). 기준은 [가설].</li>
 *   <li>직접 입력 검색어가 있는데 그 가게를 근처에서 못 찾았으면 한 단계 낮춘다.</li>
 *   <li>근거(최대 3개): 검색어 가게 → 업종 테마 가게 수 → 목적의 주 지표 → 상권 활성도 순.</li>
 * </ul>
 */
final class PurposeFitExplainer {

    static final int GOOD_TOP = 20;
    static final int OK_TOP = 50;
    static final int MAX_REASONS = 3;
    /** Kakao 검색 한 번에 받는 최대 수. 이만큼 찾으면 "N곳 이상" */
    static final int KEYWORD_PAGE = 15;

    private PurposeFitExplainer() {
    }

    /** 추천 범위 역들의 A 분포 (목적 필수 조건을 넘는 역만). */
    record Ranks(double[] sorted) {

        static Ranks of(Collection<StationArea> areas, PurposeFit fit) {
            return new Ranks(areas.stream().filter(fit::meets).mapToDouble(fit::activity).sorted().toArray());
        }

        /** 이 점수보다 높은 역 비율로 "상위 N%" (1~100). 분포가 없으면 null. */
        Integer topPercent(double activity) {
            if (sorted.length == 0) {
                return null;
            }
            int higher = 0;
            for (int i = sorted.length - 1; i >= 0 && sorted[i] > activity; i--) {
                higher++;
            }
            return (int) Math.max(1, Math.min(100, Math.ceil(100.0 * (higher + 1) / sorted.length)));
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Ranks r && Arrays.equals(sorted, r.sorted);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(sorted);
        }

        @Override
        public String toString() {
            return "Ranks[" + sorted.length + "]";
        }
    }

    /**
     * @param keywordFound 직접 입력 검색어로 근처에서 찾은 가게 수 (검색어가 없으면 무시)
     */
    static PurposeFitView explain(StationArea a, PurposeFit fit, double activity, int keywordFound, Ranks ranks) {
        Integer top = ranks.topPercent(activity);
        int level = top == null ? 1 : top <= GOOD_TOP ? 0 : top <= OK_TOP ? 1 : 2;
        boolean keywordMissed = fit.keyword() != null && keywordFound == 0;
        if (keywordMissed) {
            // 테마 없이 검색어만 있는 목적(한강 산책, 영화 보기)은 그 장소가 핵심이라 못 찾으면 아쉬움 (D-46).
            // 테마가 있으면 업종 수로 이미 맞는지 본 것이라 한 단계만 내린다
            level = fit.theme() == null ? 2 : Math.min(2, level + 1);
        }
        String purposeText = fit.theme() == null ? fit.base().label()
                : fit.theme().label() + " " + fit.base().label();
        String code = switch (level) {
            case 0 -> "GOOD";
            case 1 -> "OK";
            default -> "WEAK";
        };
        String headline = purposeText + " 모임" + switch (level) {
            case 0 -> "에 잘 맞아요";
            case 1 -> "에 무난해요";
            default -> "에는 조금 아쉬워요";
        };
        return new PurposeFitView(code, headline, reasons(a, fit, keywordFound), top);
    }

    private static List<String> reasons(StationArea a, PurposeFit fit, int keywordFound) {
        List<String> out = new ArrayList<>();
        if (fit.keyword() != null) {
            String noun = fit.theme() == null ? "가게" : fit.theme().nounOrDefault();
            out.add(keywordFound == 0 ? "근처에서 '" + fit.keyword() + "' " + noun + "는 찾지 못했어요"
                    : "근처에 '" + fit.keyword() + "' " + noun + " " + keywordFound + (keywordFound >= KEYWORD_PAGE ? "곳 이상" : "곳"));
        }
        if (fit.theme() != null && fit.theme().storeBasis()) {
            Double count = a.metric(fit.theme().countMetric());
            Double pct = a.metric(fit.theme().pctMetric());
            Double noisy = a.metric(fit.theme().noisyPctMetric());
            if (count != null) {
                out.add(fit.theme().metricLabelOrDefault() + " " + Math.round(count) + "곳"
                        + (pct == null || noisy != null ? "" : " (수도권 역 중 상위 " + topOf(pct) + "%)"));
            }
            if (noisy != null) {
                out.add(noisyText(noisy) + (pct == null ? "" : ", 조용함은 수도권 역 중 상위 " + topOf(pct) + "%"));
            }
            Double river = a.metric(RIVER_METRIC);
            if ("walk".equals(fit.theme().code()) && river != null && river <= RIVER_NEAR_METERS) {
                out.add("한강까지 걸어서 약 " + walkMinutes(river) + "분");
            }
            Double large = a.metric(LARGE_SHARE_METRIC);
            if ("group".equals(fit.theme().code()) && large != null) {
                out.add("주변 식당, 주점 중 넓은 곳(100㎡ 이상) " + Math.round(large) + "%");
            }
        }
        Subpurpose.Metric primary = fit.base().weights().get(0).metric();
        Double raw = a.metric(primary.source());
        if (raw != null) {
            out.add(primary.label() + " " + Math.round(raw) + primary.unit());
        }
        Double activityPct = a.metric(Subpurpose.Metric.ACTIVITY.source());
        if (activityPct != null) {
            out.add("상권 활성도 수도권 역 중 상위 " + topOf(activityPct) + "%");
        }
        return out.size() > MAX_REASONS ? List.copyOf(out.subList(0, MAX_REASONS)) : List.copyOf(out);
    }

    /** 조용한 곳 테마 (D-48): 이 비율 미만이면 조용한 편, 이상이면 술집이 많은 편 [가설]. 수도권 역 중앙값은 약 39% */
    static final int QUIET_BELOW = 25;
    static final int NOISY_FROM = 45;

    static String noisyText(double noisyPct) {
        long p = Math.round(noisyPct);
        String feel = p < QUIET_BELOW ? "조용한 편" : p >= NOISY_FROM ? "술집이 많은 편" : "보통";
        return "술집, 노래방, PC방 비율 " + p + "% (" + feel + ")";
    }

    /** 회식 테마 (D-50, pipeline/places/restaurant_size.py): 반경 500m 회식 업태 중 시설총규모 100㎡ 이상 비율 % */
    static final String LARGE_SHARE_METRIC = "group_large_share";

    /** 산책 테마의 한강 거리 지표 (D-47, pipeline/places/green_space.py) */
    static final String RIVER_METRIC = "walk_river_m";
    static final int RIVER_NEAR_METERS = 1200;

    /** 직선거리 × 1.3 을 분속 75m 로 */
    private static long walkMinutes(double meters) {
        return Math.max(1, Math.round(meters * 1.3 / 75));
    }

    /** 백분위(높을수록 좋음) → "상위 N%" */
    private static int topOf(double pct) {
        return (int) Math.max(1, Math.min(100, Math.round(100 - pct)));
    }
}
