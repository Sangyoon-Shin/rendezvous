package com.example.meetpoint.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 프론트엔드(Vite 개발 서버 등)에서 /api/** 를 호출할 수 있도록 허용한다.
 * 허용 Origin 은 코드가 아니라 환경 변수로 관리한다.
 * Authorization 헤더(명세서 15.1 주최자·참여자 토큰)와 X-Share-Token 헤더를 허용한다.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final AppProperties appProperties;

    public CorsConfig(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(appProperties.cors().allowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "X-Share-Token", "X-Host-Token", "X-Request-Id")
                .exposedHeaders("X-Request-Id")
                .maxAge(3600);
    }
}
