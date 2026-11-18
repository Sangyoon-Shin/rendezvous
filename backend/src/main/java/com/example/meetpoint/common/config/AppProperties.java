package com.example.meetpoint.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 {@code app.*} 설정.
 *
 * @param version 서비스 버전 (Health Check 응답에 표시)
 * @param cors    CORS 설정
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String version, Cors cors) {

    /** @param allowedOrigins 허용 Origin 목록 (환경 변수 CORS_ALLOWED_ORIGINS, 쉼표 구분) */
    public record Cors(List<String> allowedOrigins) {
    }
}
