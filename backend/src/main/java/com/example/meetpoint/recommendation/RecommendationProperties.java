package com.example.meetpoint.recommendation;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 추천 설정 ({@code app.recommendation.*}).
 *
 * @param region           1단계 테스트 범위 (역 주소 앞부분, 명세서 22.9)
 * @param transitProvider  kakao | estimate (estimate 는 외부 호출 없이 그래프 추정, 화면 개발용)
 * @param routeBudget      추천 1회 경로 조회 상한 (명세서 8.4)
 * @param routeConcurrency 동시 경로 조회 수
 */
@ConfigurationProperties(prefix = "app.recommendation")
public record RecommendationProperties(String region, String transitProvider, int routeBudget, int routeConcurrency) {

    public RecommendationProperties {
        if (region == null || region.isBlank()) {
            region = "서울";
        }
        transitProvider = transitProvider == null || transitProvider.isBlank()
                ? "kakao" : transitProvider.trim().toLowerCase();
        if (!transitProvider.equals("kakao") && !transitProvider.equals("estimate")) {
            throw new IllegalArgumentException("TRANSIT_PROVIDER 는 kakao 또는 estimate: " + transitProvider);
        }
        if (routeBudget <= 0) {
            routeBudget = 40;
        }
        if (routeConcurrency <= 0) {
            routeConcurrency = 4;
        }
    }

    public boolean estimateOnly() {
        return transitProvider.equals("estimate");
    }
}
