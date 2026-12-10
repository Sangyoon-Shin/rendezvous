package com.example.meetpoint.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 001-member US1 ~ US3 (quickstart 1 · 2절): 로그인 · 로그아웃, 방장은 회원, 로그인/비회원 참여.
 * 로컬 PostGIS 와 개발용 로그인으로 실제 HTTP 흐름을 확인한다 (카카오는 부르지 않음).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.rate-limit.recommend-per-hour=100"})
class MemberFlowTest {

    private static final String PREFIX = "t001-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JdbcTemplate jdbc;
    private static String stationA;
    private static String stationB;

    @LocalServerPort
    int port;

    @BeforeAll
    static void db() throws Exception {
        jdbc = LocalDb.require();
        stationA = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '강남' LIMIT 1", String.class);
        stationB = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '홍대입구' LIMIT 1", String.class);
    }

    @AfterEach
    void cleanup() {
        LocalDb.cleanup(jdbc, PREFIX);
    }

    private ApiClient client() {
        return new ApiClient(port);
    }

    private static JsonNode json(HttpResponse<String> res) {
        return JSON.readTree(res.body());
    }

    private static String createBody(String title) {
        return "{\"subpurposeCode\":\"DINING_MEAL\",\"title\":\"" + title + "\"}";
    }

    private String joinBody(String nickname, String station) {
        return "{\"nickname\":\"" + nickname + "\",\"originStationId\":\"" + station + "\"}";
    }

    // ------------------------------------------------------------ US1

    @Test
    void us1_loginRotatesSessionAndLogoutEndsIt() throws Exception {
        ApiClient a = client();
        a.get("/oauth2/authorization/kakao");           // 로그인 전 세션
        String before = a.cookie("JSESSIONID");
        assertThat(before).isNotBlank();

        HttpResponse<String> login = a.devLogin(PREFIX + "상윤");
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(a.cookie("JSESSIONID")).isNotEqualTo(before);       // 세션 고정 방지 (FR-023)

        HttpResponse<String> me = a.get("/api/me");
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(json(me).get("nickname").asString()).isEqualTo(PREFIX + "상윤");
        assertThat(me.body()).doesNotContain("kakao").doesNotContain("dev-");   // 카카오 회원번호 비노출

        // 같은 계정으로 다른 기기에서 로그인해도 회원은 하나 (US1-2)
        ApiClient other = client();
        other.devLogin(PREFIX + "상윤");
        assertThat(json(other.get("/api/me")).get("id").asLong()).isEqualTo(json(me).get("id").asLong());

        assertThat(a.post("/api/auth/logout", "").statusCode()).isEqualTo(204);
        HttpResponse<String> after = a.get("/api/me");
        assertThat(after.statusCode()).isEqualTo(401);
        assertThat(after.body()).contains("LOGIN_REQUIRED");
    }

    @Test
    void us6_nicknameCanBeChangedWithinLimit() throws Exception {
        ApiClient a = client();
        a.devLogin(PREFIX + "닉");
        HttpResponse<String> ok = a.patch("/api/me", "{\"nickname\":\"" + PREFIX + "새닉\"}", null);
        assertThat(ok.statusCode()).isEqualTo(200);
        assertThat(json(ok).get("nickname").asString()).isEqualTo(PREFIX + "새닉");
        assertThat(a.patch("/api/me", "{\"nickname\":\"" + "가".repeat(21) + "\"}", null).statusCode()).isEqualTo(400);
        // 정리 기준 이름을 되돌린다
        a.patch("/api/me", "{\"nickname\":\"" + PREFIX + "닉\"}", null);
    }

    // ------------------------------------------------------------ US2

    @Test
    void us2_onlyMembersCreateAndOnlyTheOwnerManagesFromAnyDevice() throws Exception {
        ApiClient anon = client();
        HttpResponse<String> denied = anon.post("/api/meetings", createBody("금요 저녁"));
        assertThat(denied.statusCode()).isEqualTo(401);
        assertThat(denied.body()).contains("LOGIN_REQUIRED");

        ApiClient host = client();
        host.devLogin(PREFIX + "방장");
        HttpResponse<String> created = host.post("/api/meetings", createBody("금요 저녁"));
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode body = json(created);
        assertThat(body.get("hostToken").isNull()).isTrue();            // 회원 모임은 주최자 토큰을 주지 않는다 (R5)
        assertThat(body.get("meeting").get("hostIsMember").asBoolean()).isTrue();
        String share = body.get("shareToken").asString();

        // 같은 회원, 다른 기기: 방장 권한 그대로 (US2-3)
        ApiClient hostOtherDevice = client();
        hostOtherDevice.devLogin(PREFIX + "방장");
        assertThat(json(hostOtherDevice.get("/api/meetings/" + share)).get("host").asBoolean()).isTrue();
        assertThat(hostOtherDevice.patch("/api/meetings/" + share, "{\"title\":\"바뀐 제목\"}", null).statusCode())
                .isEqualTo(200);

        // 다른 회원 · 비회원은 방장 동작 불가 (US2-4)
        ApiClient stranger = client();
        stranger.devLogin(PREFIX + "남");
        assertThat(stranger.patch("/api/meetings/" + share, "{\"title\":\"x\"}", null).statusCode()).isEqualTo(403);
        assertThat(anon.patch("/api/meetings/" + share, "{\"title\":\"x\"}", null).statusCode()).isEqualTo(401);
        assertThat(json(anon.get("/api/meetings/" + share)).get("host").asBoolean()).isFalse();
    }

    // ------------------------------------------------------------ US3

    @Test
    void us3_memberAndGuestParticipationAndClaim() throws Exception {
        ApiClient host = client();
        host.devLogin(PREFIX + "방장");
        String share = json(host.post("/api/meetings", createBody("모임"))).get("shareToken").asString();

        // 회원 참여 → 계정에 연결, 같은 회원 재참여는 409 (FR-013)
        ApiClient member = client();
        member.devLogin(PREFIX + "회원");
        HttpResponse<String> joined = member.post("/api/meetings/" + share + "/participants", joinBody("지영", stationA));
        assertThat(joined.statusCode()).isEqualTo(201);
        long memberPid = json(joined).get("participant").get("id").asLong();
        assertThat(jdbc.queryForObject("SELECT member_id IS NOT NULL FROM participant WHERE id = ?", Boolean.class,
                memberPid)).isTrue();
        HttpResponse<String> again = member.post("/api/meetings/" + share + "/participants", joinBody("지영2", stationA));
        assertThat(again.statusCode()).isEqualTo(409);
        assertThat(again.body()).contains("ALREADY_JOINED_AS_MEMBER");

        // 다른 기기에서 로그인만으로 본인 정보 수정 (FR-014)
        ApiClient memberOther = client();
        memberOther.devLogin(PREFIX + "회원");
        assertThat(memberOther.patch("/api/participants/" + memberPid, "{\"maxTravelMinutes\":50}", null).statusCode())
                .isEqualTo(200);
        JsonNode view = json(memberOther.get("/api/meetings/" + share));
        assertThat(view.get("myParticipantId").asLong()).isEqualTo(memberPid);
        assertThat(view.get("memberParticipant").asBoolean()).isTrue();

        // 비회원 참여는 지금처럼 토큰 (FR-015), 다른 참여자에게 회원 정보 비노출 (FR-025)
        ApiClient guest = client();
        HttpResponse<String> guestJoin = guest.post("/api/meetings/" + share + "/participants", joinBody("현우", stationB));
        assertThat(guestJoin.statusCode()).isEqualTo(201);
        String guestToken = json(guestJoin).get("participantToken").asString();
        long guestPid = json(guestJoin).get("participant").get("id").asLong();
        String guestView = guest.get("/api/meetings/" + share, guestToken).body();
        assertThat(guestView).doesNotContain("memberId").doesNotContain(PREFIX + "회원").doesNotContain("dev-");

        // 비회원이 나중에 같은 브라우저에서 로그인 → 참여를 계정에 연결 (claim)
        guest.devLogin(PREFIX + "현우");
        HttpResponse<String> claimed = guest.post("/api/me/participations/claim",
                "{\"shareToken\":\"" + share + "\",\"participantToken\":\"" + guestToken + "\"}");
        assertThat(claimed.statusCode()).isEqualTo(200);
        ApiClient guestOther = client();
        guestOther.devLogin(PREFIX + "현우");
        assertThat(json(guestOther.get("/api/meetings/" + share)).get("myParticipantId").asLong()).isEqualTo(guestPid);

        // 남의 참여는 가져올 수 없다 (토큰이 없으면 403)
        HttpResponse<String> steal = member.post("/api/me/participations/claim",
                "{\"shareToken\":\"" + share + "\",\"participantToken\":\"wrong-token-value\"}");
        assertThat(steal.statusCode()).isEqualTo(403);
    }
}
