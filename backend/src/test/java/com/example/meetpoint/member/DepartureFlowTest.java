package com.example.meetpoint.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.example.meetpoint.common.security.Tokens;
import com.example.meetpoint.departure.TravelTimes;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 귀가 마감 · 출발 · 귀가 흐름 (W-8, specs/006-departure-time US1 · US2 · US4, SC-005).
 * 이동 시간은 외부 경로를 부르지 않도록 고정값(가영 40분, 나영 50분)을 돌려주는 가짜로 바꾼다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.auth.dev-login-enabled=true", "app.ai.conditions.enabled=false"})
class DepartureFlowTest {

    private static final String PREFIX = "t006-";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JdbcTemplate jdbc;
    private static String hongdae;
    private static String gangnam;
    private static final LocalDate D1 = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(2);

    @LocalServerPort
    int port;

    @MockitoBean
    TravelTimes travelTimes;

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

    private static HttpResponse<String> homeBy(ApiClient c, long id, String value, String token) throws Exception {
        return c.put("/api/participants/" + id + "/home-by",
                "{\"homeBy\":" + (value == null ? "null" : "\"" + value + "\"") + "}", token);
    }

    @SuppressWarnings("unchecked")
    private void fakeTravel() {
        when(travelTimes.lookup(anyLong(), any(), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            List<Participant> people = (List<Participant>) inv.getArgument(4);
            Map<Long, TravelTimes.Travel> out = new LinkedHashMap<>();
            for (Participant p : people) {
                out.put(p.id(), switch (p.nickname()) {
                    case "가영" -> new TravelTimes.Travel(TravelTimes.Status.OK, 40, false);
                    case "나영" -> new TravelTimes.Travel(TravelTimes.Status.OK, 50, false);
                    default -> new TravelTimes.Travel(TravelTimes.Status.NO_ORIGIN, null, false);
                });
            }
            return new TravelTimes.Lookup(out, TravelTimes.Source.ROUTE, 0);
        });
    }

    @Test
    void homeByDeadlineAndDepartureTimes() throws Exception {
        fakeTravel();
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\",\"schedule\":{\"mode\":\"HOST\","
                + "\"time\":{\"date\":\"" + D1 + "\",\"start\":\"18:00\",\"end\":\"21:00\"}}}")).get("shareToken").asString();
        Guest a = join(share, "가영", hongdae);
        Guest b = join(share, "나영", gangnam);
        long c = json(host.post("/api/meetings/" + share + "/participants/by-host",
                "{\"nickname\":\"다영\",\"originStationId\":\"" + hongdae + "\"}")).get("id").asLong();

        // 귀가 마감: 본인 저장 · 지우기, 30분 단위만 (FR-001)
        assertThat(json(homeBy(a.client(), a.id(), "23:00", a.token())).get("homeBy").asString()).isEqualTo("23:00");
        assertThat(homeBy(b.client(), b.id(), "21:30", b.token()).statusCode()).isEqualTo(200);
        assertThat(homeBy(b.client(), b.id(), "21:15", b.token()).statusCode()).isEqualTo(400);
        assertThat(homeBy(b.client(), b.id(), "25:00", b.token()).statusCode()).isEqualTo(400);
        // 권한: 남의 마감 403, 방장은 자기가 추가한 사람만 (FR-002, SC-005)
        assertThat(homeBy(b.client(), a.id(), "22:00", b.token()).statusCode()).isEqualTo(403);
        assertThat(homeBy(host, a.id(), "22:00", null).statusCode()).isIn(401, 403);
        assertThat(homeBy(host, c, "22:00", null).statusCode()).isEqualTo(200);
        assertThat(homeBy(new ApiClient(port), a.id(), "22:00", null).statusCode()).isEqualTo(401);

        // 시간만 확정 → 장소 기다림, 귀가 마감은 참여자 모두에게 (Q3 B)
        JsonNode waiting = json(b.client().get("/api/meetings/" + share + "/departures", b.token()));
        assertThat(waiting.get("ready").asBoolean()).isFalse();
        assertThat(waiting.get("reason").asString()).isEqualTo("NO_PLACE");
        assertThat(waiting.get("homeBys").get(String.valueOf(a.id())).asString()).isEqualTo("23:00");
        // 초대 링크만 연 방문자는 못 본다 (FR-013)
        assertThat(new ApiClient(port).get("/api/meetings/" + share + "/departures").statusCode()).isEqualTo(403);

        // 장소 확정 (기존 투표 · 확정 흐름 대신 DB 로) + 나영 "안 돼요"
        jdbc.update("""
                UPDATE meeting SET confirmed_station_group_id = ?, confirmed_station_name = '홍대입구', confirmed_at = now()
                WHERE share_token_hash = ?""", hongdae, Tokens.hash(share));
        b.client().put("/api/participants/" + b.id() + "/attendance", "{\"answer\":\"NO\"}", b.token());

        JsonNode v = json(b.client().get("/api/meetings/" + share + "/departures", b.token()));
        assertThat(v.get("ready").asBoolean()).isTrue();
        assertThat(v.get("placeName").asString()).isEqualTo("홍대입구");
        assertThat(v.get("start").asString()).isEqualTo("18:00");
        JsonNode rows = v.get("rows");
        assertThat(rows.size()).isEqualTo(3);
        // 본인(나영) 먼저: 50분 → 17:00 출발, 21:50 도착, 마감 21:30 보다 20분 늦음, 20:40 에 일어나야
        assertThat(rows.get(0).get("nickname").asString()).isEqualTo("나영");
        assertThat(rows.get(0).get("me").asBoolean()).isTrue();
        assertThat(rows.get(0).get("leaveBy").get("time").asString()).isEqualTo("17:00");
        assertThat(rows.get(0).get("homeArrival").get("time").asString()).isEqualTo("21:50");
        assertThat(rows.get(0).get("homeStatus").asString()).isEqualTo("LATE");
        assertThat(rows.get(0).get("lateMinutes").asInt()).isEqualTo(20);
        assertThat(rows.get(0).get("leaveVenueBy").get("time").asString()).isEqualTo("20:40");
        assertThat(rows.get(0).get("attendance").asString()).isEqualTo("NO");
        // 가영: 40분 → 17:10 출발, 21:40 도착, 마감 23:00 안
        assertThat(rows.get(1).get("nickname").asString()).isEqualTo("가영");
        assertThat(rows.get(1).get("leaveBy").get("time").asString()).isEqualTo("17:10");
        assertThat(rows.get(1).get("homeStatus").asString()).isEqualTo("OK");
        assertThat(rows.get(1).get("homeBy").asString()).isEqualTo("23:00");
        // 다영: 출발지 없음 → 시각 칸 없음
        assertThat(rows.get(2).get("status").asString()).isEqualTo("NO_ORIGIN");
        assertThat(rows.get(2).has("leaveBy")).isFalse();
        assertThat(v.toString()).doesNotContain("\"lat\"").doesNotContain("역 근처");   // 좌표 · 출발지 표시 없음

        // 확정한 곳까지 모두의 경로: 추천 결과가 없어도 우리 노선 데이터로 그린다. 링크만 연 방문자는 못 본다
        assertThat(new ApiClient(port).get("/api/meetings/" + share + "/confirmed-route").statusCode()).isEqualTo(403);
        JsonNode route = json(b.client().get("/api/meetings/" + share + "/confirmed-route", b.token()));
        assertThat(route.get("ready").asBoolean()).as(route.toString()).isTrue();
        for (JsonNode p : route.get("card").get("participants")) {
            if (!p.get("nickname").asString().equals("나영")) {
                continue;
            }
            assertThat(p.get("routeScope").asString()).isEqualTo("FULL");
            assertThat(p.get("durationMinutes").asInt()).isEqualTo(50);   // 출발 시각과 같은 시간
            assertThat(p.get("legs").toString()).contains("2호선").contains("\"lat\"");
        }

        // 마감을 지우면 판정 없음
        homeBy(b.client(), b.id(), null, b.token());
        JsonNode cleared = json(b.client().get("/api/meetings/" + share + "/departures", b.token()));
        assertThat(cleared.get("rows").get(0).get("homeStatus").asString()).as(cleared.toString()).isEqualTo("NONE");
        assertThat(cleared.get("homeBys").get(String.valueOf(b.id())).isNull()).isTrue();

        // 내 모임: 약속 끝 시각 (FR-017)
        assertThat(json(host.get("/api/me/meetings")).get(0).get("timeEnd").asString()).isEqualTo("21:00");
    }

    @Test
    void meetingWithoutTimeHasNoDepartures() throws Exception {
        ApiClient host = new ApiClient(port);
        host.devLogin(PREFIX + "방장2");
        String share = json(host.post("/api/meetings", "{\"subpurposeCode\":\"DINING_MEAL\"}")).get("shareToken").asString();
        JsonNode v = json(host.get("/api/meetings/" + share + "/departures"));
        assertThat(v.get("ready").asBoolean()).isFalse();
        assertThat(v.get("reason").asString()).isEqualTo("NO_TIME");
    }
}
