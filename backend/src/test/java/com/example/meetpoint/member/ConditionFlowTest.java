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
 * "더 하고 싶은 말" 저장 흐름 (W-7, specs/005-nl-conditions US1 · US2 · US3). AI 는 끈다 (헌법 VI, 크레딧) —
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
}
