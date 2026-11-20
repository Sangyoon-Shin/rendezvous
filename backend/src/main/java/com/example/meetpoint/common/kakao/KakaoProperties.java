package com.example.meetpoint.common.kakao;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Kakao REST API 설정 ({@code app.kakao.*}). 키는 backend/.env 의 KAKAO_REST_API_KEY 에서만 읽는다.
 *
 * @param restApiKey      REST API 키 (비어 있으면 미구성)
 * @param baseUrl         API 기본 주소
 * @param timeoutMs       요청 타임아웃
 * @param routeDailyFree  대중교통 경로 API 일일 무료 호출 수 (카카오 공지 1,000건, 초과 시 건당 과금 — Phase 0)
 * @param localDailyFree  장소·주소 검색 API 일일 무료 호출 수. 키워드 장소 검색·주소 변환이 각각 100,000건
 *                        (카카오 쿼터 문서 일간 쿼터, 2026-11-20 확인). 두 API 를 한 카운터로 세므로 100,000 이면 어느 쪽도 넘지 않는다
 * @param dailyUsageRatio 무료 한도 중 실제로 쓸 비율 (명세서 16.3: 90%)
 * @param routeDailyCap   테스트 단계 추가 상한 (0 이면 없음). 실제 상한 = min(무료 × 비율, 이 값)
 * @param localDailyCap   장소·주소 검색 테스트 단계 추가 상한 (0 이면 없음)
 */
@ConfigurationProperties(prefix = "app.kakao")
public record KakaoProperties(String restApiKey, String baseUrl, int timeoutMs, int routeDailyFree,
                              int localDailyFree, double dailyUsageRatio, int routeDailyCap, int localDailyCap) {

    @org.springframework.boot.context.properties.bind.ConstructorBinding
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
            localDailyFree = 100000;
        }
        if (dailyUsageRatio <= 0 || dailyUsageRatio > 1) {
            dailyUsageRatio = 0.9;
        }
        routeDailyCap = Math.max(0, routeDailyCap);
        localDailyCap = Math.max(0, localDailyCap);
    }

    /** 테스트 상한 없는 형식 (단위 테스트용). */
    public KakaoProperties(String restApiKey, String baseUrl, int timeoutMs, int routeDailyFree, int localDailyFree,
                           double dailyUsageRatio) {
        this(restApiKey, baseUrl, timeoutMs, routeDailyFree, localDailyFree, dailyUsageRatio, 0, 0);
    }

    public boolean configured() {
        return restApiKey != null && !restApiKey.isBlank();
    }
}
