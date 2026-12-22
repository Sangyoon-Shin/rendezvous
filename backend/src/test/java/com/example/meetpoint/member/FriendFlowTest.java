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
 * 친구 · 그룹 · 순위 · 초대 (W-4, specs/002-friends US1 ~ US4). 개발용 로그인 회원으로 실제 HTTP 를 부른다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.ai.conditions.enabled=false",
                "app.rate-limit.friend-write-per-hour=10000"})
class FriendFlowTest {

    private static final String PREFIX = "t004-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JdbcTemplate jdbc;
    private static String hongdae;

    @LocalServerPort
    int port;

    @BeforeAll
    static void db() throws Exception {
        jdbc = LocalDb.require();
        hongdae = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '홍대입구' LIMIT 1", String.class);
    }

    @AfterEach
    void cleanup() {
        LocalDb.cleanup(jdbc, PREFIX);
    }

    private static JsonNode json(HttpResponse<String> r) {
        return JSON.readTree(r.body());
    }

    private ApiClient login(String name) throws Exception {
        ApiClient c = new ApiClient(port);
        c.devLogin(PREFIX + name);
        return c;
    }

    private static String code(ApiClient c) throws Exception {
        return json(c.get("/api/me/friends")).get("code").asString();
    }

    private static long memberId(String name) {
        return jdbc.queryForObject("SELECT id FROM member WHERE nickname = ?", Long.class, PREFIX + name);
    }

    @Test
    void requestAcceptDeclineCancelAndUnfriend() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient c = login("민수");
        String ca = code(a), cb = code(b), cc = code(c);
        assertThat(ca).hasSize(8).matches("[A-HJ-NP-Z2-9]{8}");
        assertThat(code(a)).isEqualTo(ca);   // 다시 열어도 같은 코드

        // 요청 → 상대 받은 요청 · 내 보낸 요청
        assertThat(json(a.post("/api/me/friends/requests", "{\"code\":\"" + cb.toLowerCase() + "\"}")).get("status").asString())
                .isEqualTo("REQUESTED");
        assertThat(json(b.get("/api/me/friends")).get("received").get(0).get("nickname").asString()).isEqualTo(PREFIX + "지영");
        assertThat(json(a.get("/api/me/friends")).get("sent").get(0).get("code").asString()).isEqualTo(cb);

        // 수락 → 둘 다 친구, 요청 사라짐
        assertThat(b.post("/api/me/friends/requests/" + ca + "/accept", "{}").statusCode()).isEqualTo(200);
        JsonNode av = json(a.get("/api/me/friends"));
        assertThat(av.get("friends").get(0).get("code").asString()).isEqualTo(cb);
        assertThat(av.get("sent").size()).isZero();
        assertThat(json(b.get("/api/me/friends")).get("friends").get(0).get("code").asString()).isEqualTo(ca);

        // 이미 친구 · 내 코드 · 없는 코드
        assertThat(a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}").statusCode()).isEqualTo(409);
        assertThat(a.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}").statusCode()).isEqualTo(400);
        assertThat(a.post("/api/me/friends/requests", "{\"code\":\"ZZZZZZZZ\"}").statusCode()).isEqualTo(404);
        assertThat(a.post("/api/me/friends/requests", "{\"code\":\"짧음\"}").statusCode()).isEqualTo(404);

        // 상대가 먼저 요청했으면 내 요청으로 바로 친구 (US1-4)
        c.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}");
        assertThat(json(a.post("/api/me/friends/requests", "{\"code\":\"" + cc + "\"}")).get("status").asString())
                .isEqualTo("FRIENDS");

        // 거절 · 취소
        ApiClient d = login("하은");
        String cd = code(d);
        d.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}");
        assertThat(a.delete("/api/me/friends/requests/" + cd, null).statusCode()).isEqualTo(204);
        assertThat(json(d.get("/api/me/friends")).get("sent").size()).isZero();
        d.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}");
        assertThat(d.delete("/api/me/friends/requests/" + ca, null).statusCode()).isEqualTo(204);
        assertThat(json(a.get("/api/me/friends")).get("received").size()).isZero();

        // 끊기
        assertThat(a.delete("/api/me/friends/" + cb, null).statusCode()).isEqualTo(204);
        assertThat(json(b.get("/api/me/friends")).get("friends").size()).isZero();
        assertThat(a.delete("/api/me/friends/" + cb, null).statusCode()).isEqualTo(404);

        // 응답에 회원 번호 · 출발지가 없다 (SC-003)
        String body = a.get("/api/me/friends").body();
        assertThat(body).doesNotContain("\"id\":" + memberId("민수")).doesNotContain("memberId").doesNotContain("lat");

        // 로그인 필요
        assertThat(new ApiClient(port).get("/api/me/friends").statusCode()).isEqualTo(401);
    }

    @Test
    void groupsAreMineAndFriendsCanBeInMany() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        String ca = code(a), cb = code(b);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");

        long ssafy = json(a.post("/api/me/friends/groups", "{\"name\":\"SSAFY\"}")).get("id").asLong();
        long uni = json(a.post("/api/me/friends/groups", "{\"name\":\"대학친구\"}")).get("id").asLong();
        assertThat(a.post("/api/me/friends/groups", "{\"name\":\"SSAFY\"}").statusCode()).isEqualTo(409);
        assertThat(a.post("/api/me/friends/groups", "{\"name\":\"   \"}").statusCode()).isEqualTo(400);

        assertThat(a.put("/api/me/friends/" + cb + "/groups", "{\"groupIds\":[" + ssafy + "," + uni + "]}", null)
                .statusCode()).isEqualTo(204);
        JsonNode v = json(a.get("/api/me/friends"));
        assertThat(v.get("friends").get(0).get("groups").size()).isEqualTo(2);
        assertThat(v.get("groups").get(0).get("count").asInt()).isEqualTo(1);

        // 남의 그룹은 없는 것과 같다
        long bGroup = json(b.post("/api/me/friends/groups", "{\"name\":\"동네친구\"}")).get("id").asLong();
        assertThat(a.put("/api/me/friends/" + cb + "/groups", "{\"groupIds\":[" + bGroup + "]}", null).statusCode())
                .isEqualTo(404);
        assertThat(a.delete("/api/me/friends/groups/" + bGroup, null).statusCode()).isEqualTo(404);
        assertThat(json(b.get("/api/me/friends")).get("groups").size()).isEqualTo(1);

        // 이름 바꾸기 · 지우기 (친구는 그대로)
        assertThat(a.patch("/api/me/friends/groups/" + uni, "{\"name\":\"과 동기\"}", null).statusCode()).isEqualTo(204);
        assertThat(a.delete("/api/me/friends/groups/" + ssafy, null).statusCode()).isEqualTo(204);
        v = json(a.get("/api/me/friends"));
        assertThat(v.get("groups").get(0).get("name").asString()).isEqualTo("과 동기");
        assertThat(v.get("friends").size()).isEqualTo(1);
        assertThat(v.get("friends").get(0).get("groups").size()).isEqualTo(1);
    }

    @Test
    void rankingCountsConfirmedMeetingsThisYearTogether() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient c = login("민수");
        String ca = code(a), cb = code(b), cc = code(c);
        for (String x : new String[] {cb, cc}) {
            a.post("/api/me/friends/requests", "{\"code\":\"" + x + "\"}");
        }
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        c.post("/api/me/friends/requests/" + ca + "/accept", "{}");

        // 지영이 방장인 모임 4개: 서준 3번 · 민수 1번 함께, 그중 하나는 확정 전 · 하나는 작년
        long a1 = meetingWith(a, "서준", "민수");
        long a2 = meetingWith(a, "서준");
        long a3 = meetingWith(a, "서준");
        long open = meetingWith(a, "서준");
        long old = meetingWith(a, "민수");
        jdbc.update("UPDATE meeting SET confirmed_at = now() WHERE id IN (?, ?, ?)", a1, a2, a3);
        jdbc.update("UPDATE meeting SET confirmed_at = now() - interval '400 days' WHERE id = ?", old);
        assertThat(open).isPositive();

        JsonNode fs = json(a.get("/api/me/friends")).get("friends");
        assertThat(fs.get(0).get("code").asString()).isEqualTo(cb);
        assertThat(fs.get(0).get("met").asInt()).isEqualTo(3);
        assertThat(fs.get(1).get("met").asInt()).isEqualTo(1);
        // 서준 쪽에서도 지영과 3번
        assertThat(json(b.get("/api/me/friends")).get("friends").get(0).get("met").asInt()).isEqualTo(3);
    }

    @Test
    void sharedMeetingsShowWhenWhereAndWithWhomOnlyToFriends() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient c = login("민수");
        String ca = code(a), cb = code(b), cc = code(c);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        long past = meetingWith(a, "서준", "민수");
        long future = meetingWith(a, "서준");
        long open = meetingWith(a, "서준");
        long other = meetingWith(a, "민수");
        jdbc.update("UPDATE meeting SET confirmed_at = now() - interval '3 days', confirmed_station_name = '신촌(지하)', "
                + "time_date = (now() AT TIME ZONE 'Asia/Seoul')::date - 2, time_start_min = 1110, time_end_min = 1200, "
                + "time_confirmed_at = now() WHERE id = ?", past);
        jdbc.update("UPDATE meeting SET confirmed_at = now(), confirmed_station_name = '종각', "
                + "time_date = (now() AT TIME ZONE 'Asia/Seoul')::date + 5, time_start_min = 1080, time_end_min = 1200, "
                + "time_confirmed_at = now() WHERE id = ?", future);
        jdbc.update("UPDATE meeting SET confirmed_at = now() WHERE id = ?", other);
        assertThat(open).isPositive();

        // 최근 날짜부터, 확정 전 모임과 서준이 없는 모임은 빠진다
        JsonNode list = json(a.get("/api/me/friends/" + cb + "/meetings"));
        assertThat(list.size()).isEqualTo(2);
        assertThat(list.get(0).get("place").asString()).isEqualTo("종각");
        JsonNode met = list.get(1);
        assertThat(met.get("place").asString()).isEqualTo("신촌");
        assertThat(met.get("start").asString()).isEqualTo("18:30");
        assertThat(met.get("with").size()).isEqualTo(1);
        assertThat(met.get("with").get(0).get("nickname").asString()).isEqualTo("민수");
        assertThat(met.get("with").get(0).get("code").isNull()).isTrue();   // 민수는 내 친구가 아니라 코드를 주지 않는다

        // 마지막으로 만난 날은 지난 약속만
        assertThat(json(a.get("/api/me/friends")).get("friends").get(0).get("lastMet").asString())
                .isEqualTo(met.get("date").asString());

        // 친구가 아니면 못 본다, 로그인 필요
        assertThat(a.get("/api/me/friends/" + cc + "/meetings").statusCode()).isEqualTo(404);
        assertThat(new ApiClient(port).get("/api/me/friends/" + cb + "/meetings").statusCode()).isEqualTo(401);
    }

    @Test
    void groupMembersAreReplacedTogether() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient c = login("민수");
        String ca = code(a), cb = code(b), cc = code(c);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        long g = json(a.post("/api/me/friends/groups", "{\"name\":\"SSAFY\"}")).get("id").asLong();
        String path = "/api/me/friends/groups/" + g + "/members";

        assertThat(a.put(path, "{\"codes\":[\"" + cb + "\"]}", null).statusCode()).isEqualTo(204);
        assertThat(json(a.get("/api/me/friends")).get("groups").get(0).get("count").asInt()).isEqualTo(1);
        // 친구가 아닌 사람이 섞이면 그대로 둔다, 남의 그룹은 없는 것과 같다
        assertThat(a.put(path, "{\"codes\":[\"" + cc + "\"]}", null).statusCode()).isEqualTo(404);
        assertThat(b.put(path, "{\"codes\":[]}", null).statusCode()).isEqualTo(404);
        assertThat(json(a.get("/api/me/friends")).get("groups").get(0).get("count").asInt()).isEqualTo(1);
        assertThat(a.put(path, "{\"codes\":[]}", null).statusCode()).isEqualTo(204);
        assertThat(json(a.get("/api/me/friends")).get("groups").get(0).get("count").asInt()).isZero();
    }

    @Test
    void hostInvitesFriendsAndInviteShowsInMyMeetings() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient stranger = login("모르는");
        String ca = code(a), cb = code(b), cs = code(stranger);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        String share = json(a.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\",\"title\":\"초대 모임\"}"))
                .get("shareToken").asString();

        // 친구 아닌 사람이 섞이면 아무도 초대하지 않는다
        assertThat(a.post("/api/meetings/" + share + "/invites", "{\"codes\":[\"" + cb + "\",\"" + cs + "\"]}")
                .statusCode()).isEqualTo(404);
        assertThat(json(b.get("/api/me/meetings")).size()).isZero();
        // 방장만
        assertThat(b.post("/api/meetings/" + share + "/invites", "{\"codes\":[\"" + ca + "\"]}").statusCode()).isIn(401, 403);

        assertThat(json(a.post("/api/meetings/" + share + "/invites", "{\"codes\":[\"" + cb + "\"]}")).get("invited").asInt())
                .isEqualTo(1);
        JsonNode mine = json(b.get("/api/me/meetings"));
        assertThat(mine.get(0).get("role").asString()).isEqualTo("INVITED");
        assertThat(mine.get(0).get("shareToken").asString()).isEqualTo(share);
    }

    @Test
    void unfriendClearsBothSidesGroupsAndTheyCanBefriendAgain() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        String ca = code(a), cb = code(b);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        long ga = json(a.post("/api/me/friends/groups", "{\"name\":\"동네친구\"}")).get("id").asLong();
        long gb = json(b.post("/api/me/friends/groups", "{\"name\":\"SSAFY\"}")).get("id").asLong();
        a.put("/api/me/friends/" + cb + "/groups", "{\"groupIds\":[" + ga + "]}", null);
        b.put("/api/me/friends/" + ca + "/groups", "{\"groupIds\":[" + gb + "]}", null);

        // 서준이 끊어도 둘 다 끊기고, 양쪽 그룹에서 빠진다 (그룹 자체는 남음)
        assertThat(b.delete("/api/me/friends/" + ca, null).statusCode()).isEqualTo(204);
        JsonNode av = json(a.get("/api/me/friends")), bv = json(b.get("/api/me/friends"));
        assertThat(av.get("friends").size()).isZero();
        assertThat(bv.get("friends").size()).isZero();
        assertThat(av.get("groups").get(0).get("count").asInt()).isZero();
        assertThat(bv.get("groups").get(0).get("count").asInt()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM friendship WHERE ? IN (member_low, member_high)", Integer.class,
                memberId("지영"))).isZero();
        // 끊긴 뒤에는 그룹에 넣을 수 없다
        assertThat(a.put("/api/me/friends/" + cb + "/groups", "{\"groupIds\":[" + ga + "]}", null).statusCode()).isEqualTo(404);

        // 다시 맺기: 요청 → 수락, 그룹은 비어서 시작
        assertThat(json(a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}")).get("status").asString()).isEqualTo("REQUESTED");
        assertThat(b.post("/api/me/friends/requests/" + ca + "/accept", "{}").statusCode()).isEqualTo(200);
        JsonNode again = json(a.get("/api/me/friends")).get("friends");
        assertThat(again.size()).isEqualTo(1);
        assertThat(again.get(0).get("groups").size()).isZero();
    }

    @Test
    void requestsCannotBeAcceptedTwiceOrBySender() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        String ca = code(a), cb = code(b);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        // 같은 요청 두 번은 하나로
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        assertThat(json(b.get("/api/me/friends")).get("received").size()).isEqualTo(1);
        // 보낸 사람이 자기 요청을 수락할 수 없다
        assertThat(a.post("/api/me/friends/requests/" + cb + "/accept", "{}").statusCode()).isEqualTo(404);
        assertThat(b.post("/api/me/friends/requests/" + ca + "/accept", "{}").statusCode()).isEqualTo(200);
        // 두 번 수락 · 이미 친구에게 요청 · 없는 요청 거절
        assertThat(b.post("/api/me/friends/requests/" + ca + "/accept", "{}").statusCode()).isEqualTo(404);
        assertThat(b.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}").statusCode()).isEqualTo(409);
        assertThat(b.delete("/api/me/friends/requests/" + ca, null).statusCode()).isEqualTo(404);
        // 코드는 소문자 · 하이픈이 섞여도 같은 사람
        ApiClient c = login("민수");
        assertThat(json(c.post("/api/me/friends/requests", "{\"code\":\"" + ca.substring(0, 4).toLowerCase() + "-" + ca.substring(4) + "\"}"))
                .get("person").get("code").asString()).isEqualTo(ca);
    }

    @Test
    void withdrawingRemovesFriendshipsRequestsAndGroups() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient c = login("민수");
        String ca = code(a), cb = code(b);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        c.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}");
        long gb = json(b.post("/api/me/friends/groups", "{\"name\":\"대학친구\"}")).get("id").asLong();
        b.put("/api/me/friends/" + ca + "/groups", "{\"groupIds\":[" + gb + "]}", null);

        assertThat(a.delete("/api/me", null).statusCode()).isEqualTo(204);
        JsonNode bv = json(b.get("/api/me/friends"));
        assertThat(bv.get("friends").size()).isZero();
        assertThat(bv.get("groups").get(0).get("count").asInt()).isZero();
        assertThat(json(c.get("/api/me/friends")).get("sent").size()).isZero();
        // 탈퇴한 사람의 코드는 없는 코드와 같다
        assertThat(b.post("/api/me/friends/requests", "{\"code\":\"" + ca + "\"}").statusCode()).isEqualTo(404);
    }

    @Test
    void favoritesAreSeparateFromGroupsAndClearedOnUnfriend() throws Exception {
        ApiClient a = login("지영");
        ApiClient b = login("서준");
        ApiClient c = login("민수");
        String ca = code(a), cb = code(b), cc = code(c);
        a.post("/api/me/friends/requests", "{\"code\":\"" + cb + "\"}");
        b.post("/api/me/friends/requests/" + ca + "/accept", "{}");
        assertThat(a.put("/api/me/friends/" + cb + "/favorite", "{\"favorite\":true}", null).statusCode()).isEqualTo(204);
        JsonNode f = json(a.get("/api/me/friends")).get("friends").get(0);
        assertThat(f.get("favorite").asBoolean()).isTrue();
        assertThat(f.get("groups").size()).isZero();   // 즐겨찾기는 그룹과 따로
        // 상대 쪽에는 보이지 않는다
        assertThat(json(b.get("/api/me/friends")).get("friends").get(0).get("favorite").asBoolean()).isFalse();
        // 친구가 아니면 즐겨찾기 불가
        assertThat(a.put("/api/me/friends/" + cc + "/favorite", "{\"favorite\":true}", null).statusCode()).isEqualTo(404);
        // 끄기 · 끊으면 지워짐
        a.put("/api/me/friends/" + cb + "/favorite", "{\"favorite\":false}", null);
        assertThat(json(a.get("/api/me/friends")).get("friends").get(0).get("favorite").asBoolean()).isFalse();
        a.put("/api/me/friends/" + cb + "/favorite", "{\"favorite\":true}", null);
        a.delete("/api/me/friends/" + cb, null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM friend_favorite WHERE owner_member = ?", Integer.class,
                memberId("지영"))).isZero();
    }

    /** 지영(방장)이 만든 모임에 친구들을 회원 참여자로 넣는다. */
    private long meetingWith(ApiClient host, String... names) throws Exception {
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\"}")).get("shareToken").asString();
        long meetingId = jdbc.queryForObject("SELECT id FROM meeting ORDER BY id DESC LIMIT 1", Long.class);
        for (String n : names) {
            ApiClient g = new ApiClient(port);
            long pid = json(g.post("/api/meetings/" + share + "/participants",
                    "{\"nickname\":\"" + n + "\",\"originStationId\":\"" + hongdae + "\"}")).get("participant").get("id").asLong();
            jdbc.update("UPDATE participant SET member_id = ? WHERE id = ?", memberId(n), pid);
        }
        return meetingId;
    }
}
