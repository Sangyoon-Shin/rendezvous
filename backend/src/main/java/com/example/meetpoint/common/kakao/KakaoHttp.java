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

    public KakaoHttp(KakaoProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(props.timeoutMs())).build();
    }

    public boolean configured() {
        return props.configured();
    }

    /** 응답 본문과 HTTP 상태. 네트워크 오류는 {@link KakaoCallException}. */
    public Response get(String pathAndQuery) {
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
}
