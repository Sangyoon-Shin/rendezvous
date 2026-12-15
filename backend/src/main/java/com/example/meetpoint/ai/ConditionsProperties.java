package com.example.meetpoint.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * "더 하고 싶은 말" 조건 Agent 설정 ({@code app.ai.conditions.*}, W-7). 키 · 주소는 spring.ai.openai(GMS) 를 쓴다.
 *
 * @param enabled   false 면 AI 를 부르지 않는다 (테스트 · 크레딧 보호)
 * @param model     조건 해석 모델 (기본 gpt-6-luna — Tool 과 함께 쓸 수 있는 모델, D-77)
 * @param reasoningEffort 추론형 모델 생각 깊이 (비우면 보내지 않음)
 * @param temperature 비우면 보내지 않음 (기본 0, D-78)
 * @param timeoutMs 문장 하나의 전체 시간 제한 (Tool 왕복 포함)
 * @param dailyCap  하루 문장 수 상한 (서버 메모리) [가설]
 */
@ConfigurationProperties(prefix = "app.ai.conditions")
public record ConditionsProperties(boolean enabled, String model, String reasoningEffort, Double temperature, int timeoutMs,
                                   int dailyCap) {

    public ConditionsProperties {
        if (model == null || model.isBlank()) {
            model = "gpt-6-luna";
        }
        if (timeoutMs <= 0) {
            timeoutMs = 20000;
        }
        dailyCap = Math.max(0, dailyCap);
    }
}
