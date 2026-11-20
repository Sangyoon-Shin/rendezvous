package com.example.meetpoint.recommendation;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 추천 설정 ({@code app.recommendation.*}).
 *
 * @param region           추천 범위: 역 주소 앞부분(시·도) 목록, 쉼표 구분 (D-38, 기존 서울만)
 * @param transitProvider  kakao | estimate (estimate 는 외부 호출 없이 그래프 추정, 화면 개발용)
 * @param routeBudget      추천 1회 첫 경로 조회 상한 (명세서 8.4, 목표 40)
 * @param jobCallBudget    작업당 총 경로 호출 예산, 재시도 포함 (명세서 16.3, 50)
 * @param routeConcurrency 작업 안 동시 경로 조회 수 (명세서 16.3, 5)
 */
@ConfigurationProperties(prefix = "app.recommendation")
public record RecommendationProperties(String region, String transitProvider, int routeBudget, int jobCallBudget,
                                       int routeConcurrency) {

    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public RecommendationProperties {
        if (region == null || region.isBlank()) {
            region = "서울,경기,인천";   // D-38 (기존 서울)
        }
        transitProvider = transitProvider == null || transitProvider.isBlank()
                ? "kakao" : transitProvider.trim().toLowerCase();
        if (!transitProvider.equals("kakao") && !transitProvider.equals("estimate")) {
            throw new IllegalArgumentException("TRANSIT_PROVIDER 는 kakao 또는 estimate: " + transitProvider);
        }
        if (routeBudget <= 0) {
            routeBudget = 40;
        }
        if (jobCallBudget < routeBudget) {
            jobCallBudget = Math.max(routeBudget, 50);
        }
        if (routeConcurrency <= 0) {
            routeConcurrency = 5;
        }
    }

    /** 이전 형식 (테스트용): 작업 예산 50 */
    public RecommendationProperties(String region, String transitProvider, int routeBudget, int routeConcurrency) {
        this(region, transitProvider, routeBudget, 50, routeConcurrency);
    }

    public boolean estimateOnly() {
        return transitProvider.equals("estimate");
    }
}
