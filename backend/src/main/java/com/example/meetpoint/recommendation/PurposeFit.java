package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.purpose.CustomPurposeDictionary.Theme;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Metric;
import java.util.ArrayList;
import java.util.List;

/**
 * 이번 추천의 목적 적합도 기준: 기본 목적 + (직접 입력이면) 업종 테마 (D-40).
 *
 * <ul>
 *   <li>필수 조건: 목적의 필수 지표 ≥ 1, 그리고 테마 가게가 반경 500m 에 1곳 이상 (테마 지표가 없으면 보지 않음).</li>
 *   <li>A = 테마가 없으면 목적 점수. 있으면 (1 − {@link #THEME_WEIGHT}) × 목적 점수 + {@link #THEME_WEIGHT} × 테마 백분위.</li>
 *   <li>공공 분류로 셀 수 없는 테마(storeBasis=false)는 순위에 쓰지 않고 가게 검색에만 쓴다.</li>
 * </ul>
 *
 * @param theme   업종 테마 (없으면 null)
 * @param keyword 가게 검색어 (없으면 null)
 */
public record PurposeFit(Subpurpose base, Theme theme, String keyword) {

    /** 테마 가중치 [가설] */
    public static final double THEME_WEIGHT = 0.5;

    public static PurposeFit of(Subpurpose base) {
        return new PurposeFit(base, null, null);
    }

    private boolean ranksTheme() {
        return theme != null && theme.storeBasis();
    }

    public boolean meets(StationArea a) {
        if (!RecommendationRules.meetsPurpose(a, base)) {
            return false;
        }
        if (!ranksTheme()) {
            return true;
        }
        Double count = a.metric(theme.countMetric());
        return count == null || count >= 1;
    }

    public double activity(StationArea a) {
        double score = RecommendationRules.activityScore(a, base);
        if (!ranksTheme()) {
            return score;
        }
        Double pct = a.metric(theme.pctMetric());
        if (pct == null) {
            return score;
        }
        double w = theme.weightOr(THEME_WEIGHT);
        return Math.round(((1 - w) * score + w * Math.min(100, Math.max(0, pct))) * 10) / 10.0;
    }

    public List<Metric> metrics(StationArea a) {
        List<Metric> out = new ArrayList<>(RecommendationRules.metrics(a, base));
        if (ranksTheme()) {
            Double raw = a.metric(theme.countMetric());
            Double pct = a.metric(theme.pctMetric());
            out.add(new Metric("facility.count.theme." + theme.code(), theme.metricLabelOrDefault(), "A", raw, "곳",
                    pct, raw == null ? "MISSING" : "AVAILABLE", "DERIVED"));
            Double noisy = a.metric(theme.noisyPctMetric());
            if (noisy != null) {   // 조용한 곳 테마 (D-48): 위 점수는 이 비율로 깎은 조용함 백분위
                out.add(new Metric("facility.share.noisy." + theme.code(), "반경 500m 술집, 노래방, PC방 비율", "A", noisy,
                        "%", null, "AVAILABLE", "DERIVED"));
            }
        }
        return out;
    }
}
