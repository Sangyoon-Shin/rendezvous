package com.example.meetpoint.common.kakao;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Kakao REST API 설정 ({@code app.kakao.*}). 키는 backend/.env 의 KAKAO_REST_API_KEY 에서만 읽는다.
 *
 * @param restApiKey REST API 키 (비어 있으면 미구성)
 * @param baseUrl    API 기본 주소
 * @param timeoutMs  요청 타임아웃
 */
@ConfigurationProperties(prefix = "app.kakao")
public record KakaoProperties(String restApiKey, String baseUrl, int timeoutMs) {

    public KakaoProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://dapi.kakao.com";
        }
        if (timeoutMs <= 0) {
            timeoutMs = 5000;
        }
    }

    public boolean configured() {
        return restApiKey != null && !restApiKey.isBlank();
    }
}
