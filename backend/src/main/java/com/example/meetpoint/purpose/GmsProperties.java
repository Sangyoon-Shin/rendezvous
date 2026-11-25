package com.example.meetpoint.purpose;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SSAFY GMS (OpenAI 호환) 설정 ({@code app.gms.*}). 직접 입력 목적 중 사전에 없는 말만 해석하는 데 쓴다 (D-40).
 * 키는 backend/.env 의 GMS_API_KEY 에서만 읽는다.
 *
 * @param purposeEnabled false 면 LLM 을 부르지 않고 사전·기본 목적으로만 해석
 * @param dailyCap       하루 호출 상한 (서버 메모리, 재시작하면 0부터) [가설]
 */
@ConfigurationProperties(prefix = "app.gms")
public record GmsProperties(String apiKey, String baseUrl, String model, int timeoutMs, boolean purposeEnabled,
                            int dailyCap) {

    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public GmsProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://gms.ssafy.io/gmsapi/api.openai.com/v1";
        }
        if (model == null || model.isBlank()) {
            model = "gpt-4o-mini";
        }
        if (timeoutMs <= 0) {
            timeoutMs = 5000;
        }
        dailyCap = Math.max(0, dailyCap);
    }

    public boolean configured() {
        return purposeEnabled && apiKey != null && !apiKey.isBlank() && dailyCap > 0;
    }
}
