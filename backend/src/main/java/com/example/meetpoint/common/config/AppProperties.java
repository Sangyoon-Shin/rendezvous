package com.example.meetpoint.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 {@code app.*} 설정.
 *
 * @param version 서비스 버전 (Health Check 응답에 표시)
 * @param cors    CORS 설정
 * @param health  Health Check 노출 설정
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String version, Cors cors, Health health) {

    public AppProperties {
        if (health == null) {
            health = new Health(true);
        }
    }

    /** @param allowedOrigins 허용 Origin 목록 (환경 변수 CORS_ALLOWED_ORIGINS, 쉼표 구분) */
    public record Cors(List<String> allowedOrigins) {
    }

    /** @param exposeDetails false 면 Health 응답에서 프로필·구성 요소 상세를 숨긴다 (HEALTH_EXPOSE_DETAILS) */
    public record Health(boolean exposeDetails) {
    }
}
