package com.example.meetpoint.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 모임 시간 조율 흐름 (W-5, specs/003-schedule US1 ~ US6, SC-003 · SC-007). 실제 HTTP 로 방장(개발용 로그인)과
 * 비회원 참여자 둘이 응답 → 겹침 → 확정 → 장소 추천 열림, 방장이 정하기 · 참석 표시, 예전 모임을 확인한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.ai.conditions.enabled=false"})
class ScheduleFlowTest {

    private static final String PREFIX = "t005-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JdbcTemplate jdbc;
    private static String hongdae;
    private static String gangnam;
    private static final LocalDate D1 = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(2);
    private static final LocalDate D2 = D1.plusDays(1);

    @LocalServerPort
    int port;

    @BeforeAll
    static void db() throws Exception {
        jdbc = LocalDb.require();
        gangnam = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '강남' LIMIT 1", String.class);
        hongdae = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '홍대입구' LIMIT 1", String.class);
    }

    @AfterEach
    void cleanup() {
        LocalDb.cleanup(jdbc, PREFIX);
    }

    private static JsonNode json(HttpResponse<String> r) {
        return JSON.readTree(r.body());
    }

    private record Guest(ApiClient client, String token, long id) {
    }

    private Guest join(String share, String nickname, String station) throws Exception {
        ApiClient c = new ApiClient(port);
        JsonNode j = json(c.post("/api/meetings/" + share + "/participants",
                "{\"nickname\":\"" + nickname + "\",\"originStationId\":\"" + station + "\"}"));
        return new Guest(c, j.get("participantToken").asString(), j.get("participant").get("id").asLong());
    }

    private HttpResponse<String> answer(Guest g, long participantId, String days) throws Exception {
        return g.client().put("/api/participants/" + participantId + "/availability", "{\"days\":" + days + "}", g.token());
    }

    @Test
    void pollFlowConfirmsTimeBeforePlaceRecommendation() throws Exception {
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장");

        // 잘못된 후보 날짜로는 모임이 만들어지지 않는다 (FR-005)
        assertThat(host.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\",\"schedule\":{\"mode\":\"POLL\","
                + "\"candidateDates\":[\"" + D1.minusDays(5) + "\"]}}").statusCode()).isEqualTo(400);

        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\",\"schedule\":{\"mode\":\"POLL\","
                + "\"candidateDates\":[\"" + D2 + "\",\"" + D1 + "\"]}}")).get("shareToken").asString();
        JsonNode empty = json(host.get("/api/meetings/" + share + "/schedule"));
        assertThat(empty.get("mode").asString()).isEqualTo("POLL");
        assertThat(empty.get("candidateDates").get(0).asString()).isEqualTo(D1.toString());   // 오름차순
        assertThat(empty.get("grid").get("start").asString()).isEqualTo("10:00");             // 기본 표 (FR-017)

        Guest a = join(share, "가영", hongdae);
        Guest b = join(share, "나영", gangnam);

        // 응답: 가영 D1 18~22 · D2 안 됨, 나영 D1 12~14 + 19~21 (FR-009)
        assertThat(answer(a, a.id(), "{\"" + D1 + "\":{\"type\":\"RANGES\",\"ranges\":[{\"start\":\"18:00\",\"end\":\"22:00\"}]},"
                + "\"" + D2 + "\":{\"type\":\"NONE\"}}").statusCode()).isEqualTo(200);
        JsonNode view = json(answer(b, b.id(), "{\"" + D1 + "\":{\"type\":\"RANGES\",\"ranges\":["
                + "{\"start\":\"19:00\",\"end\":\"21:00\"},{\"start\":\"12:00\",\"end\":\"14:00\"}]}}"));
        assertThat(view.get("grid").get("start").asString()).isEqualTo("12:00");
        assertThat(view.get("allAvailable").size()).isEqualTo(1);
        assertThat(view.get("allAvailable").get(0).get("start").asString()).isEqualTo("19:00");
        assertThat(view.get("allAvailable").get(0).get("end").asString()).isEqualTo("21:00");
        assertThat(view.get("myAvailability").get(D1.toString()).get("ranges").get(0).get("start").asString())
                .isEqualTo("12:00");
        assertThat(view.toString()).doesNotContain("역 근처");   // 닉네임 외 개인정보 없음 (FR-018)

        // 후보가 아닌 날짜 · 남의 응답은 저장 거부 (FR-014 · FR-012)
        assertThat(answer(a, a.id(), "{\"" + D2.plusDays(1) + "\":{\"type\":\"ALL_DAY\"}}").statusCode()).isEqualTo(400);
        assertThat(answer(b, a.id(), "{\"" + D1 + "\":{\"type\":\"ALL_DAY\"}}").statusCode()).isEqualTo(403);
        assertThat(new ApiClient(port).put("/api/participants/" + a.id() + "/availability",
                "{\"days\":{}}", null).statusCode()).isEqualTo(401);

        // 확정 전에는 장소 추천을 시작할 수 없다 (FR-025)
        HttpResponse<String> early = host.post("/api/meetings/" + share + "/recommendations", null);
        assertThat(early.statusCode()).isEqualTo(409);
        assertThat(early.body()).contains("시간");

        // 참여자는 확정 · 방식 변경을 못 한다 (FR-029)
        assertThat(a.client().post("/api/meetings/" + share + "/schedule/confirmation",
                "{\"date\":\"" + D1 + "\",\"start\":\"19:00\",\"end\":\"21:00\"}", a.token()).statusCode()).isIn(401, 403);

        // 안 되는 사람이 있으면 먼저 확인 (FR-023), 확인하면 확정
        String confirmBody = "{\"date\":\"" + D1 + "\",\"start\":\"18:00\",\"end\":\"21:00\"";
        JsonNode ask = json(host.post("/api/meetings/" + share + "/schedule/confirmation", confirmBody + "}"));
        assertThat(ask.get("applied").asBoolean()).isFalse();
        assertThat(ask.get("confirmation").get("unavailableNicknames").get(0).asString()).isEqualTo("나영");
        JsonNode done = json(host.post("/api/meetings/" + share + "/schedule/confirmation", confirmBody + ",\"confirm\":true}"));
        assertThat(done.get("applied").asBoolean()).isTrue();
        assertThat(done.get("schedule").get("confirmedTime").get("start").asString()).isEqualTo("18:00");
        assertThat(done.get("schedule").get("editable").asBoolean()).isFalse();
        assertThat(json(a.client().get("/api/meetings/" + share, a.token())).get("schedule").get("confirmedTime")
                .get("end").asString()).isEqualTo("21:00");

        // 확정 뒤 응답 수정 막힘 (FR-013), 장소 추천은 시간 확인을 통과한다
        assertThat(answer(a, a.id(), "{\"" + D1 + "\":{\"type\":\"ALL_DAY\"}}").statusCode()).isEqualTo(409);
        assertThat(host.post("/api/meetings/" + share + "/recommendations", null).body()).doesNotContain("먼저 만날 시간");

        // 내 모임 목록에 약속 날짜 · 시각 (FR-031)
        JsonNode mine = json(host.get("/api/me/meetings"));
        assertThat(mine.get(0).get("timeDate").asString()).isEqualTo(D1.toString());
        assertThat(mine.get(0).get("timeStart").asString()).isEqualTo("18:00");

        // 취소 후 후보 날짜를 지우면, 응답이 지워지므로 먼저 확인 (FR-007)
        assertThat(host.delete("/api/meetings/" + share + "/schedule/confirmation", null).statusCode()).isEqualTo(200);
        String onlyD1 = "{\"mode\":\"POLL\",\"candidateDates\":[\"" + D1 + "\"]";
        JsonNode drop = json(host.put("/api/meetings/" + share + "/schedule", onlyD1 + "}", null));
        assertThat(drop.get("applied").asBoolean()).isFalse();
        assertThat(drop.get("confirmation").get("droppedResponses").asInt()).isEqualTo(1);
        JsonNode after = json(host.put("/api/meetings/" + share + "/schedule", onlyD1 + ",\"confirm\":true}", null));
        assertThat(after.get("schedule").get("candidateDates").size()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT availability::text FROM participant WHERE id = ?", String.class, a.id()))
                .doesNotContain(D2.toString()).contains(D1.toString());
    }

    @Test
    void hostDecidesTimeAndParticipantsMarkAttendance() throws Exception {
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장2");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\",\"schedule\":{\"mode\":\"HOST\","
                + "\"time\":{\"date\":\"" + D1 + "\",\"start\":\"18:00\",\"end\":\"20:00\"}}}")).get("shareToken").asString();
        assertThat(json(host.get("/api/meetings/" + share)).get("schedule").get("confirmedTime").get("date").asString())
                .isEqualTo(D1.toString());

        Guest a = join(share, "가영", hongdae);
        Guest b = join(share, "나영", gangnam);
        a.client().put("/api/participants/" + a.id() + "/attendance", "{\"answer\":\"YES\"}", a.token());
        JsonNode v = json(b.client().put("/api/participants/" + b.id() + "/attendance", "{\"answer\":\"NO\"}", b.token()));
        assertThat(v.get("attendance").get("yes").get(0).get("nickname").asString()).isEqualTo("가영");
        assertThat(v.get("attendance").get("no").get(0).get("nickname").asString()).isEqualTo("나영");
        assertThat(v.get("attendance").get("mine").asString()).isEqualTo("NO");
        // 가능 시간 응답은 이 방식에서 쓰지 않는다
        assertThat(answer(a, a.id(), "{\"" + D1 + "\":{\"type\":\"ALL_DAY\"}}").statusCode()).isEqualTo(409);

        // 시간을 바꾸면 표시가 지워지므로 먼저 확인, 확인하면 초기화 (FR-028)
        String newTime = "{\"mode\":\"HOST\",\"time\":{\"date\":\"" + D1 + "\",\"start\":\"19:00\",\"end\":\"21:00\"}";
        assertThat(json(host.put("/api/meetings/" + share + "/schedule", newTime + "}", null))
                .get("confirmation").get("droppedResponses").asInt()).isEqualTo(2);
        JsonNode changed = json(host.put("/api/meetings/" + share + "/schedule", newTime + ",\"confirm\":true}", null));
        assertThat(changed.get("schedule").get("attendance").get("noResponse").size()).isEqualTo(2);

        // 방장이 정하기 → 함께 정하기: 확정이 풀리고 방장이 정했던 날짜가 후보로 (Edge Cases)
        JsonNode poll = json(host.put("/api/meetings/" + share + "/schedule",
                "{\"mode\":\"POLL\",\"candidateDates\":[\"" + D2 + "\"]}", null));
        assertThat(poll.get("schedule").get("confirmedTime").isNull()).isTrue();
        assertThat(poll.get("schedule").get("candidateDates").toString()).contains(D1.toString(), D2.toString());
    }

    @Test
    void meetingsWithoutScheduleKeepTheOldFlow() throws Exception {
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장3");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\"}")).get("shareToken").asString();
        assertThat(json(host.get("/api/meetings/" + share + "/schedule")).get("mode").isNull()).isTrue();
        assertThat(json(host.get("/api/meetings/" + share)).get("schedule").get("mode").isNull()).isTrue();
        // 시간 확인 없이 기존 규칙(참여자 2명 이상)으로 막힌다 (FR-003)
        assertThat(host.post("/api/meetings/" + share + "/recommendations", null).body()).contains("2명");
    }
}
