package com.example.meetpoint.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * 로그인 보안 기본값 (001-member spec "보안 설계 기록", quickstart 1절). DB 없이(nodb) 실제 HTTP 로 확인한다.
 * 카카오는 부르지 않는다 — 로그인 시작은 카카오 동의 화면 주소로 보내는 데서 끝난다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("nodb")
class SecurityBaselineTest {

    @LocalServerPort
    int port;

    private CookieManager cookies;
    private HttpClient client;

    @BeforeEach
    void setUp() {
        cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        client = HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body, String csrf) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        if (csrf != null) {
            b.header("X-XSRF-TOKEN", csrf);
        }
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String cookie(String name) {
        return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name))
                .map(HttpCookie::getValue).findFirst().orElse(null);
    }

    /** 보안 표 "개발용 대체 로그인이 배포에 남음": 기본 설정에서는 경로 자체가 없다. */
    @Test
    void devLoginIsAbsentByDefault() throws Exception {
        assertThat(post("/api/auth/dev-login", "{\"nickname\":\"x\"}", null).statusCode()).isEqualTo(404);
    }

    /** 보안 표 "OAuth CSRF" · "과도한 수집": 로그인 시작은 state 를 붙여 카카오로 보내고, 닉네임 범위만 요청한다. */
    @Test
    void loginStartRedirectsToKakaoWithStateAndMinimalScope() throws Exception {
        HttpResponse<String> res = get("/oauth2/authorization/kakao?redirect=/m/abc");
        assertThat(res.statusCode()).isEqualTo(302);
        String location = res.headers().firstValue("Location").orElseThrow();
        assertThat(location).startsWith("https://kauth.kakao.com/oauth/authorize").contains("state=")
                .contains("scope=profile_nickname").doesNotContain("account_email");
    }

    /** 보안 표 "로그인 상태 탈취": 세션 쿠키는 스크립트가 읽을 수 없고(HttpOnly) 다른 사이트 요청에 실리지 않는다(Lax). */
    @Test
    void sessionCookieIsHttpOnlyAndSameSiteLax() throws Exception {
        HttpResponse<String> res = get("/oauth2/authorization/kakao");
        List<String> setCookies = res.headers().allValues("Set-Cookie");
        String session = setCookies.stream().filter(c -> c.startsWith("JSESSIONID=")).findFirst().orElseThrow();
        assertThat(session).containsIgnoringCase("HttpOnly").containsIgnoringCase("SameSite=Lax");
    }

    /** 보안 표 "CSRF": 세션 쿠키가 실린 변경 요청은 CSRF 토큰이 있어야 한다. */
    @Test
    void sessionRequestsWithoutCsrfTokenAreRejected() throws Exception {
        get("/oauth2/authorization/kakao");   // 세션 생성
        get("/api/health");                    // XSRF-TOKEN 쿠키 받기
        String csrf = cookie("XSRF-TOKEN");
        assertThat(csrf).isNotBlank();

        HttpResponse<String> without = post("/api/auth/logout", "", null);
        assertThat(without.statusCode()).isEqualTo(403);
        assertThat(without.body()).contains("FORBIDDEN");

        assertThat(post("/api/auth/logout", "", csrf).statusCode()).isEqualTo(204);
    }

    /** 보안 표 "OAuth CSRF": 우리가 시작하지 않은 state 로 돌아오면 로그인되지 않는다. */
    @Test
    void callbackWithForgedStateDoesNotLogIn() throws Exception {
        get("/oauth2/authorization/kakao");
        HttpResponse<String> res = get("/login/oauth2/code/kakao?code=forged&state=forged");
        assertThat(res.statusCode()).isEqualTo(302);
        assertThat(res.headers().firstValue("Location").orElseThrow()).endsWith("/?login=failed");
        assertThat(get("/api/me").statusCode()).isEqualTo(401);
    }

    /** 회원 전용 경로는 비로그인 시 LOGIN_REQUIRED (화면이 로그인 안내를 띄우는 코드). */
    @Test
    void memberOnlyPathNeedsLogin() throws Exception {
        HttpResponse<String> res = get("/api/me");
        assertThat(res.statusCode()).isEqualTo(401);
        assertThat(res.body()).contains("LOGIN_REQUIRED");
    }

    /** 보안 표 "오픈 리다이렉트": 외부 주소를 넘겨도 로그인 뒤 돌아갈 곳으로 보관하지 않는다 (실패 시에도 "/" 기준). */
    @Test
    void cancelledLoginGoesHomeWithNotice() throws Exception {
        get("/oauth2/authorization/kakao?redirect=https://evil.com");
        HttpResponse<String> res = get("/login/oauth2/code/kakao?error=access_denied&state=forged");
        assertThat(res.statusCode()).isEqualTo(302);
        assertThat(res.headers().firstValue("Location").orElseThrow()).doesNotContain("evil.com");
    }
}
