package com.example.meetpoint.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 프로필 사진 (12-21): 올리기 · 형식 검사 · 크기 제한 · 친구만 보기 · 지우기. 실제 HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.ai.conditions.enabled=false",
                "app.rate-limit.friend-write-per-hour=10000"})
class AvatarFlowTest {

    private static final String PREFIX = "t-avatar-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** PNG 파일 머리 + 아무 바이트 (형식 확인은 머리만 본다) */
    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R' };
    private static JdbcTemplate jdbc;

    @LocalServerPort
    int port;

    @BeforeAll
    static void db() throws Exception {
        jdbc = LocalDb.require();
    }

    @AfterEach
    void cleanup() {
        LocalDb.cleanup(jdbc, PREFIX);
    }

    private ApiClient login(String name) throws Exception {
        ApiClient c = new ApiClient(port);
        c.devLogin(PREFIX + name);
        return c;
    }

    private static String code(ApiClient c) throws Exception {
        return JSON.readTree(c.get("/api/me/friends").body()).get("code").asString();
    }

    @Test
    void uploadCheckFriendOnlyAndDelete() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient stranger = login("모름");
        String ca = code(a), cb = code(b);

        assertThat(a.get("/api/me/avatar").statusCode()).isEqualTo(404);
        assertThat(JSON.readTree(a.get("/api/me/avatar/info").body()).get("version").isNull()).isTrue();

        // 형식 · 크기
        assertThat(a.putBytes("/api/me/avatar", "image/png", "<svg onload=alert(1)>".getBytes()).statusCode()).isEqualTo(400);
        assertThat(a.putBytes("/api/me/avatar", "image/svg+xml", "<svg/>".getBytes()).statusCode()).isEqualTo(400);
        byte[] big = new byte[AvatarController.MAX_BYTES + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThat(a.putBytes("/api/me/avatar", "image/png", big).statusCode()).isEqualTo(400);

        // 올리기 → 내 사진 · 버전
        assertThat(a.putBytes("/api/me/avatar", "image/png", PNG).statusCode()).isEqualTo(204);
        HttpResponse<String> mine = a.get("/api/me/avatar");
        assertThat(mine.statusCode()).isEqualTo(200);
        assertThat(mine.headers().firstValue("Content-Type").orElse("")).startsWith("image/png");
        assertThat(JSON.readTree(a.get("/api/me/avatar/info").body()).get("version").asLong()).isPositive();

        // 친구만 볼 수 있다
        assertThat(b.get("/api/me/friends/" + ca + "/avatar").statusCode()).isEqualTo(404);
        b.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}");
        a.post("/api/me/friends/requests/" + cb + "/accept", "{}");
        assertThat(b.get("/api/me/friends/" + ca + "/avatar").statusCode()).isEqualTo(200);
        assertThat(stranger.get("/api/me/friends/" + ca + "/avatar").statusCode()).isEqualTo(404);

        // 지우기
        assertThat(a.delete("/api/me/avatar", null).statusCode()).isEqualTo(204);
        assertThat(b.get("/api/me/friends/" + ca + "/avatar").statusCode()).isEqualTo(404);
    }

    @Test
    void loginRequired() throws Exception {
        assertThat(new ApiClient(port).get("/api/me/avatar").statusCode()).isEqualTo(401);
    }
}
