package com.example.meetpoint.common.kakao;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Kakao REST API 설정 ({@code app.kakao.*}). 키는 backend/.env 의 KAKAO_REST_API_KEY 에서만 읽는다.
 *
 * @param restApiKey      REST API 키 (비어 있으면 미구성)
 * @param baseUrl         API 기본 주소
 * @param timeoutMs       요청 타임아웃
 * @param routeDailyFree  대중교통 경로 API 일일 무료 호출 수 (카카오 공지 1,000건, 초과 시 건당 과금 — Phase 0)
 * @param localDailyFree  장소·주소 검색 API 일일 무료 호출 수 [가설: 콘솔에서 확인 필요]
 * @param dailyUsageRatio 무료 한도 중 실제로 쓸 비율 (명세서 16.3: 90%)
 */
@ConfigurationProperties(prefix = "app.kakao")
public record KakaoProperties(String restApiKey, String baseUrl, int timeoutMs, int routeDailyFree,
                              int localDailyFree, double dailyUsageRatio) {

    public KakaoProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://dapi.kakao.com";
        }
        if (timeoutMs <= 0) {
            timeoutMs = 5000;
        }
        if (routeDailyFree <= 0) {
            routeDailyFree = 1000;
        }
        if (localDailyFree <= 0) {
            localDailyFree = 10000;
        }
        if (dailyUsageRatio <= 0 || dailyUsageRatio > 1) {
            dailyUsageRatio = 0.9;
        }
    }

    public boolean configured() {
        return restApiKey != null && !restApiKey.isBlank();
    }
}
