package com.example.meetpoint.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 001-member US4 내 장소 · US5 내 모임 · US6 탈퇴 (quickstart 2절 #8 ~ #11). 로컬 PostGIS + 개발용 로그인.
 * 장소 상한은 테스트를 짧게 하려고 3개로 낮춘다.
 */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.member.saved-place-limit=3"})
class MemberPagesTest {

    private static final String PREFIX = "t001p-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JdbcTemplate jdbc;
    private static String station;

    @LocalServerPort
    int port;

    @BeforeAll
    static void db() throws Exception {
        jdbc = LocalDb.require();
        station = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '강남' LIMIT 1", String.class);
    }

    @AfterEach
    void cleanup() {
        LocalDb.cleanup(jdbc, PREFIX);
    }

    private ApiClient login(String nickname) throws Exception {
        ApiClient c = new ApiClient(port);
        assertThat(c.devLogin(PREFIX + nickname).statusCode()).isEqualTo(200);
        return c;
    }

    private static JsonNode json(HttpResponse<String> res) {
        return JSON.readTree(res.body());
    }

    private static String place(String label, double lat, double lng) {
        return "{\"label\":\"" + label + "\",\"displayName\":\"" + label + " 근처 역\",\"lat\":" + lat + ",\"lng\":" + lng + "}";
    }

    // ------------------------------------------------------------ US4

    @Test
    void us4_savedPlacesAreMineOnlyAndLimited() throws Exception {
        ApiClient me = login("장소");
        HttpResponse<String> home = me.post("/api/me/places", place("집", 37.5495123, 126.9139456));
        assertThat(home.statusCode()).isEqualTo(201);
        long homeId = json(home).get("id").asLong();
        assertThat(json(home).get("lat").asDouble()).isEqualTo(37.5495123);
        me.post("/api/me/places", place("회사", 37.5, 127.03));
        me.post("/api/me/places", place("학교", 37.45, 126.95));

        HttpResponse<String> over = me.post("/api/me/places", place("넷째", 37.4, 127.0));
        assertThat(over.statusCode()).isEqualTo(409);
        assertThat(over.body()).contains("SAVED_PLACE_LIMIT");
        assertThat(json(me.get("/api/me/places")).size()).isEqualTo(3);

        // 수정 · 잘못된 좌표
        assertThat(me.patch("/api/me/places/" + homeId, place("우리집", 37.55, 126.92), null).statusCode()).isEqualTo(200);
        assertThat(me.post("/api/me/places", place("바다", 10.0, 126.9)).statusCode()).isEqualTo(400);

        // 남의 장소는 없는 것과 같다 (404)
        ApiClient other = login("남");
        assertThat(json(other.get("/api/me/places")).size()).isZero();
        assertThat(other.patch("/api/me/places/" + homeId, place("뺏기", 37.5, 127.0), null).statusCode()).isEqualTo(404);
        assertThat(other.delete("/api/me/places/" + homeId, null).statusCode()).isEqualTo(404);

        assertThat(me.delete("/api/me/places/" + homeId, null).statusCode()).isEqualTo(204);
        assertThat(json(me.get("/api/me/places")).size()).isEqualTo(2);
    }

    /** SC-006 · 보안 표 "저장 좌표 노출" · "카카오 토큰 유출": 다른 사람 응답과 서버 로그에 저장 좌표 · 회원번호가 없다. */
    @Test
    void us4_savedCoordinatesAreNotShownToOthers(CapturedOutput output) throws Exception {
        ApiClient host = login("방장");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\"}")).get("shareToken").asString();
        ApiClient me = login("출발");
        // 저장 장소 좌표로 참여 (화면이 저장 장소를 출발지로 채운 것과 같다)
        me.post("/api/me/places", place("집", 37.5551234, 126.9361234));
        HttpResponse<String> joined = me.post("/api/meetings/" + share + "/participants",
                "{\"nickname\":\"나\",\"origin\":{\"label\":\"집\",\"lat\":37.5551234,\"lng\":126.9361234}}");
        assertThat(joined.statusCode()).isEqualTo(201);
        String seenByHost = host.get("/api/meetings/" + share).body();
        assertThat(seenByHost).doesNotContain("37.5551234").doesNotContain("126.9361234").contains("근처");
        assertThat(output.getAll()).doesNotContain("37.5551234").doesNotContain("126.9361234")
                .doesNotContain("kakao_id").doesNotContainPattern("dev-[0-9a-f]{24}");
    }

    // ------------------------------------------------------------ US5

    @Test
    void us5_myMeetingsListsHostedAndJoinedNewestFirst() throws Exception {
        ApiClient a = login("에이");
        ApiClient b = login("비");
        String aMeeting = json(a.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\",\"title\":\"에이 모임\"}"))
                .get("shareToken").asString();
        String bMeeting = json(b.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\",\"title\":\"비 모임\"}"))
                .get("shareToken").asString();
        assertThat(a.post("/api/meetings/" + bMeeting + "/participants",
                "{\"nickname\":\"에이\",\"originStationId\":\"" + station + "\"}").statusCode()).isEqualTo(201);

        JsonNode list = json(a.get("/api/me/meetings"));
        assertThat(list.size()).isEqualTo(2);
        assertThat(list.get(0).get("title").asString()).isEqualTo("비 모임");          // 최신순
        assertThat(list.get(0).get("role").asString()).isEqualTo("PARTICIPANT");
        assertThat(list.get(0).get("purposeLabel").asString()).isNotBlank();
        assertThat(list.get(1).get("role").asString()).isEqualTo("HOST");
        assertThat(list.get(1).get("status").asString()).isEqualTo("OPEN");
        // 목록의 링크로 그 모임을 맞는 권한으로 연다
        assertThat(json(a.get("/api/meetings/" + list.get(1).get("shareToken").asString())).get("host").asBoolean())
                .isTrue();

        // 남의 목록에는 안 보이고, 방장이 지운 모임은 참여자 목록에서도 사라진다
        assertThat(json(login("씨").get("/api/me/meetings")).size()).isZero();
        assertThat(b.delete("/api/meetings/" + bMeeting, null).statusCode()).isEqualTo(204);
        assertThat(json(a.get("/api/me/meetings")).size()).isEqualTo(1);
        assertThat(aMeeting).isNotBlank();
    }

    // ------------------------------------------------------------ US6

    @Test
    void us6_withdrawIsBlockedWhileHostingThenRemovesEverything() throws Exception {
        ApiClient me = login("탈퇴");
        long oldId = json(me.get("/api/me")).get("id").asLong();
        me.post("/api/me/places", place("집", 37.55, 126.92));
        String mine = json(me.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\"}")).get("shareToken").asString();

        ApiClient host = login("남의방장");
        String other = json(host.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\"}")).get("shareToken").asString();
        long pid = json(me.post("/api/meetings/" + other + "/participants",
                "{\"nickname\":\"탈퇴자\",\"originStationId\":\"" + station + "\"}")).get("participant").get("id").asLong();

        HttpResponse<String> blocked = me.delete("/api/me", null);
        assertThat(blocked.statusCode()).isEqualTo(409);
        assertThat(blocked.body()).contains("HOSTING_ACTIVE_MEETINGS");

        assertThat(me.delete("/api/meetings/" + mine, null).statusCode()).isEqualTo(204);
        assertThat(me.delete("/api/me", null).statusCode()).isEqualTo(204);
        assertThat(me.get("/api/me").statusCode()).isEqualTo(401);                 // 세션도 끝남

        assertThat(jdbc.queryForObject("SELECT count(*) FROM member WHERE id = ?", Integer.class, oldId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM saved_place WHERE member_id = ?", Integer.class, oldId))
                .isZero();
        // 참여한 모임에는 이름이 남고 계정 연결만 끊긴다
        assertThat(jdbc.queryForObject("SELECT member_id IS NULL FROM participant WHERE id = ?", Boolean.class, pid))
                .isTrue();

        // 다시 로그인하면 새 회원 (이전 장소 · 모임 없음)
        ApiClient again = login("탈퇴");
        assertThat(json(again.get("/api/me")).get("id").asLong()).isNotEqualTo(oldId);
        assertThat(json(again.get("/api/me/places")).size()).isZero();
        assertThat(json(again.get("/api/me/meetings")).size()).isZero();
    }
}
