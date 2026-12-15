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
 * "더 하고 싶은 말" 저장 흐름 (W-7, specs/005-nl-conditions US1 · US2 · US3, 005-nl-conditions-2 가능 시간 · 귀가 마감). AI 는 끈다 (헌법 VI, 크레딧) —
 * 미리보기는 UNAVAILABLE, 저장 · 방장 제안 · 권한은 실제 HTTP 로 확인한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.ai.conditions.enabled=false"})
class ConditionFlowTest {

    private static final String PREFIX = "t007-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JdbcTemplate jdbc;
    private static String gangnam;
    private static String hongdae;

    @LocalServerPort
    int port;

    @BeforeAll
    static void db() throws Exception {
        jdbc = LocalDb.require();
        gangnam = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '강남' LIMIT 1", String.class);
        hongdae = jdbc.queryForObject("SELECT id FROM station_group WHERE name = '홍대입구' LIMIT 1", String.class);
        assertThat(jdbc.queryForObject("SELECT to_regclass('participant_suggestion') IS NOT NULL", Boolean.class)).isTrue();
    }

    @AfterEach
    void cleanup() {
        LocalDb.cleanup(jdbc, PREFIX);
    }

    private static JsonNode json(HttpResponse<String> r) {
        return JSON.readTree(r.body());
    }

    @Test
    void applyChangesOnlyMyConditionsAndSendsMeetingRequestsToHost() throws Exception {
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\"}")).get("shareToken").asString();

        ApiClient guest = new ApiClient(port);
        JsonNode joined = json(guest.post("/api/meetings/" + share + "/participants",
                "{\"nickname\":\"지영\",\"originStationId\":\"" + hongdae + "\"}"));
        String token = joined.get("participantToken").asString();
        long pid = joined.get("participant").get("id").asLong();

        // AI 를 끈 상태: 미리보기는 "직접 고쳐 주세요" (막히지 않음)
        HttpResponse<String> preview = guest.post("/api/participants/" + pid + "/conditions/preview",
                "{\"text\":\"환승은 한 번까지만, 강남 쪽은 빼줘\"}", token);
        assertThat(preview.statusCode()).isEqualTo(200);
        assertThat(json(preview).get("source").asString()).isEqualTo("UNAVAILABLE");

        // 확인 저장: 본인 조건(환승 1회) + 방장 제안(강남 제외, 식사 목적)
        HttpResponse<String> applied = guest.post("/api/participants/" + pid + "/conditions/apply",
                "{\"maxTransfers\":1,\"excludeStationIds\":[\"" + gangnam + "\"],\"purposeHint\":\"DINING_MEAL\"}", token);
        assertThat(applied.statusCode()).isEqualTo(200);
        assertThat(json(applied).get("suggestionsAdded").asInt()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT max_transfers FROM participant WHERE id = ?", Integer.class, pid)).isEqualTo(1);

        // 방장에게만 제안이 보인다 (원문 없음)
        JsonNode hostView = json(host.get("/api/meetings/" + share));
        assertThat(hostView.get("suggestions").size()).isEqualTo(2);
        assertThat(hostView.get("suggestions").get(0).get("nickname").asString()).isEqualTo("지영");
        assertThat(host.get("/api/meetings/" + share).body()).doesNotContain("빼줘");
        assertThat(json(guest.get("/api/meetings/" + share, token)).get("suggestions").size()).isZero();

        // 범위 밖 값은 저장 거부
        assertThat(guest.post("/api/participants/" + pid + "/conditions/apply", "{\"maxTravelMinutes\":500}", token)
                .statusCode()).isEqualTo(400);
        assertThat(guest.post("/api/participants/" + pid + "/conditions/apply",
                "{\"excludeStationIds\":[\"NOPE\"]}", token).statusCode()).isEqualTo(400);

        // 남은 내 조건을 바꿀 수 없다
        ApiClient stranger = new ApiClient(port);
        assertThat(stranger.post("/api/participants/" + pid + "/conditions/apply", "{\"maxTransfers\":0}", null)
                .statusCode()).isEqualTo(401);
        assertThat(host.post("/api/participants/" + pid + "/conditions/preview", "{\"text\":\"환승 없이\"}", null)
                .statusCode()).isEqualTo(403);

        // 방장이 제안을 닫는다 (참여자는 못 닫음)
        long sid = hostView.get("suggestions").get(0).get("id").asLong();
        assertThat(guest.delete("/api/meetings/" + share + "/suggestions/" + sid, token).statusCode()).isIn(401, 403);
        assertThat(host.delete("/api/meetings/" + share + "/suggestions/" + sid, null).statusCode()).isEqualTo(204);
        assertThat(json(host.get("/api/meetings/" + share)).get("suggestions").size()).isEqualTo(1);
    }

    @Test
    void applySavesAvailabilityAndHomeByThroughScheduleAndDepartureRules() throws Exception {
        LocalDate d1 = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(3);
        LocalDate d2 = d1.plusDays(1);
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"CAFE_TALK\",\"schedule\":{\"mode\":\"POLL\","
                + "\"candidateDates\":[\"" + d1 + "\",\"" + d2 + "\"]}}")).get("shareToken").asString();
        ApiClient guest = new ApiClient(port);
        JsonNode joined = json(guest.post("/api/meetings/" + share + "/participants",
                "{\"nickname\":\"지영\",\"originStationId\":\"" + hongdae + "\"}"));
        String token = joined.get("participantToken").asString();
        long pid = joined.get("participant").get("id").asLong();

        // 먼저 d2 는 화면에서 종일 가능으로 넣어 둔다
        assertThat(guest.put("/api/participants/" + pid + "/availability",
                "{\"days\":{\"" + d2 + "\":{\"type\":\"ALL_DAY\"}}}", token).statusCode()).isEqualTo(200);

        // 확인 저장: d1 저녁 + 귀가 마감. 말하지 않은 d2 는 그대로 (spec US1-2)
        HttpResponse<String> applied = guest.post("/api/participants/" + pid + "/conditions/apply",
                "{\"availability\":[{\"date\":\"" + d1 + "\",\"type\":\"RANGES\",\"ranges\":[{\"start\":\"18:00\",\"end\":\"24:00\"}]}],"
                        + "\"homeBy\":\"22:00\"}", token);
        assertThat(applied.statusCode()).isEqualTo(200);
        assertThat(json(applied).get("availabilityDays").asInt()).isEqualTo(1);
        assertThat(json(applied).get("homeByChanged").asBoolean()).isTrue();

        JsonNode mine = json(guest.get("/api/meetings/" + share + "/schedule", token)).get("myAvailability");
        assertThat(mine.get(d1.toString()).get("ranges").get(0).get("start").asString()).isEqualTo("18:00");
        assertThat(mine.get(d2.toString()).get("type").asString()).isEqualTo("ALL_DAY");
        assertThat(jdbc.queryForObject("SELECT home_by_min FROM participant WHERE id = ?", Integer.class, pid)).isEqualTo(1320);

        // 후보가 아닌 날짜 · 범위 밖 시각은 아무것도 저장하지 않는다
        assertThat(guest.post("/api/participants/" + pid + "/conditions/apply",
                "{\"availability\":[{\"date\":\"" + d2.plusDays(5) + "\",\"type\":\"ALL_DAY\"}],\"homeBy\":\"21:00\"}", token)
                .statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT home_by_min FROM participant WHERE id = ?", Integer.class, pid)).isEqualTo(1320);

        // 가능 시간을 아직 안 넣은 참여자도 귀가 마감만 저장할 수 있다 (availability 열이 NULL)
        ApiClient other = new ApiClient(port);
        JsonNode joined2 = json(other.post("/api/meetings/" + share + "/participants",
                "{\"nickname\":\"민수\",\"originStationId\":\"" + gangnam + "\"}"));
        assertThat(other.post("/api/participants/" + joined2.get("participant").get("id").asLong() + "/conditions/apply",
                "{\"homeBy\":\"23:00\"}", joined2.get("participantToken").asString()).statusCode()).isEqualTo(200);

        // 지우기, 남은 못 씀
        assertThat(guest.post("/api/participants/" + pid + "/conditions/apply", "{\"clearHomeBy\":true}", token)
                .statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT home_by_min FROM participant WHERE id = ?", Integer.class, pid)).isNull();
        assertThat(new ApiClient(port).post("/api/participants/" + pid + "/conditions/apply", "{\"homeBy\":\"22:00\"}", null)
                .statusCode()).isEqualTo(401);
    }
}
