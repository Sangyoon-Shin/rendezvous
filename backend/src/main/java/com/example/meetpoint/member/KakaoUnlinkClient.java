package com.example.meetpoint.member;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 시 카카오 연결 끊기 (001-member research R6). 로그인 때 카카오 토큰을 저장하지 않으므로 Admin 키로 끊는다.
 * Admin 키는 이 호출에만 쓰고, 키 · 카카오 회원번호 · 응답 원문은 로그에 남기지 않는다.
 */
@Component
public class KakaoUnlinkClient {

    private final String adminKey;
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public KakaoUnlinkClient(@Value("${app.auth.kakao-admin-key:}") String adminKey,
                             @Value("${app.auth.kakao-api-base-url:https://kapi.kakao.com}") String baseUrl) {
        this.adminKey = adminKey == null ? "" : adminKey.strip();
        this.baseUrl = baseUrl;
    }

    public boolean configured() {
        return !adminKey.isEmpty();
    }

    /** @return 끊었으면 true. 키가 없거나 실패하면 false (탈퇴 자체는 계속 진행한다). */
    public boolean unlink(String kakaoId) {
        if (!configured() || kakaoId == null || kakaoId.startsWith("dev-")) {
            return false;
        }
        String form = "target_id_type=user_id&target_id=" + URLEncoder.encode(kakaoId, StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/user/unlink"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "KakaoAK " + adminKey)
                .header("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        try {
            return http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }
}
