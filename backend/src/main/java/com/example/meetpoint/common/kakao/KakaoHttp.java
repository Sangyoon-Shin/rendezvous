package com.example.meetpoint.common.kakao;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Kakao REST API 공통 GET 호출. 키는 헤더로만 보내고 로그에 남기지 않는다.
 * 호출 URL 에는 좌표가 들어가므로 URL 도 로그에 남기지 않는다 (명세서 15.2).
 */
@Component
public class KakaoHttp {

    private final KakaoProperties props;
    private final ObjectMapper mapper;
    private final HttpClient client;
    private final KakaoQuota quota;

    public KakaoHttp(KakaoProperties props, ObjectMapper mapper, KakaoQuota quota) {
        this.props = props;
        this.mapper = mapper;
        this.quota = quota;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(props.timeoutMs())).build();
    }

    public boolean configured() {
        return props.configured();
    }

    /**
     * 응답 본문과 HTTP 상태. 네트워크 오류는 {@link KakaoCallException}.
     * 호출 전에 일일 사용량을 1회 예약하고, 한도에 닿았으면 부르지 않고 {@link QuotaExceededException} (명세서 16.3).
     * 카카오가 한도 초과(HTTP 429 또는 본문 code -10)라고 답하면 그날은 더 부르지 않는다.
     */
    public Response get(String pathAndQuery) {
        KakaoQuota.Api api = KakaoQuota.apiOf(pathAndQuery);
        if (!quota.tryAcquire(api, 1)) {
            throw new QuotaExceededException(api);
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(props.baseUrl() + pathAndQuery))
                .timeout(Duration.ofMillis(props.timeoutMs()))
                .header("Authorization", "KakaoAK " + props.restApiKey())
                .GET().build();
        try {
            HttpResponse<String> r = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode body;
            try {
                body = mapper.readTree(r.body());
            } catch (RuntimeException e) {
                body = null;
            }
            if (r.statusCode() == 429 || (body != null && body.path("code").asInt(0) == -10)) {
                quota.markExhausted(api);
            }
            return new Response(r.statusCode(), body);
        } catch (java.io.IOException e) {
            throw new KakaoCallException("Kakao 호출 실패: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KakaoCallException("Kakao 호출 중단", e);
        }
    }

    public record Response(int status, JsonNode body) {
    }

    public static class KakaoCallException extends RuntimeException {
        public KakaoCallException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 오늘 쓸 수 있는 호출을 다 써서 부르지 않았다. */
    public static class QuotaExceededException extends KakaoCallException {
        private final KakaoQuota.Api api;

        public QuotaExceededException(KakaoQuota.Api api) {
            super("카카오 " + (api == KakaoQuota.Api.ROUTE ? "경로" : "장소 검색") + " 오늘 호출 한도에 닿았어요.", null);
            this.api = api;
        }

        public KakaoQuota.Api api() {
            return api;
        }
    }
}
