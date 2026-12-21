package com.example.meetpoint.member;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * 브라우저 한 개처럼 쿠키(세션 · XSRF-TOKEN)를 들고 다니는 테스트용 HTTP 클라이언트 (001-member).
 * 변경 요청에는 브라우저의 axios 처럼 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 붙인다.
 */
final class ApiClient {

    private final String base;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http;

    ApiClient(int port) {
        this.base = "http://localhost:" + port;
        this.http = HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET(), null);
    }

    HttpResponse<String> get(String path, String bearer) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET(), bearer);
    }

    HttpResponse<String> post(String path, String json) throws Exception {
        return post(path, json, null);
    }

    HttpResponse<String> post(String path, String json, String bearer) throws Exception {
        return send(withBody(path, "POST", json), bearer);
    }

    HttpResponse<String> patch(String path, String json, String bearer) throws Exception {
        return send(withBody(path, "PATCH", json), bearer);
    }

    HttpResponse<String> put(String path, String json, String bearer) throws Exception {
        return send(withBody(path, "PUT", json), bearer);
    }

    /** 이미지 같은 바이트 본문 올리기 (프로필 사진) */
    HttpResponse<String> putBytes(String path, String contentType, byte[] body) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body)), null);
    }

    HttpResponse<String> delete(String path, String bearer) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(base + path)).DELETE(), bearer);
    }

    /** 개발용 로그인 (research R7). 이전 응답들로 XSRF-TOKEN 쿠키를 먼저 받아 둔다. */
    HttpResponse<String> devLogin(String nickname) throws Exception {
        get("/api/health");
        return post("/api/auth/dev-login", "{\"nickname\":\"" + nickname + "\"}");
    }

    String cookie(String name) {
        return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name))
                .map(HttpCookie::getValue).findFirst().orElse(null);
    }

    private HttpRequest.Builder withBody(String path, String method, String json) {
        return HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json == null ? "" : json));
    }

    private HttpResponse<String> send(HttpRequest.Builder b, String bearer) throws Exception {
        String csrf = cookie("XSRF-TOKEN");
        if (csrf != null) {
            b.header("X-XSRF-TOKEN", csrf);
        }
        if (bearer != null) {
            b.header("Authorization", "Bearer " + bearer);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}
