package com.example.meetpoint.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI 문서 정보. Swagger UI: /swagger-ui.html */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI meetPointOpenApi(AppProperties appProperties) {
        return new OpenAPI().info(new Info()
                .title("MeetPoint API")
                .description("다중 사용자 맞춤형 모임 장소 추천 서비스 (명세서 v2.2)")
                .version(appProperties.version()));
    }
}
