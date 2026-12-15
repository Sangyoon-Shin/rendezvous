package com.example.meetpoint.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.ai.SpringAiPurposeLlmTest.FakeModel;
import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.io.ClassPathResource;

/**
 * W-7 "더 하고 싶은 말" Agent (specs/005-nl-conditions). 가짜 ChatModel 로 구조화 답 · 실패 처리 · 모델 옵션을 확인한다
 * (헌법 VI: 자동 테스트는 외부 호출 없이). 실제 GMS 예문 확인은 docs/AI.md 2절.
 */
class ConditionAgentTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T03:00:00Z"), ZoneId.of("Asia/Seoul"));
    private static final StationData DATA = new StationData(null, Map.of(
            "G1", new StationArea("G1", "강남", List.of("2호선"), 37.5, 127.0, "주소", Map.of())), "서울", "2026-09", "v1");
    private final PurposeCatalogTool catalog = new PurposeCatalogTool(new CustomPurposeDictionary());

    private ConditionAgent agent(FakeModel model, String key, boolean enabled, int timeoutMs, int cap) {
        String prompt = SpringAiPurposeLlm.read(new ClassPathResource("prompts/conditions.st"));
        return new ConditionAgent(new ConditionsProperties(enabled, "gpt-6-luna", "none", 0.0, timeoutMs, cap), key,
                ChatClient.builder(model).build(), catalog, prompt, CLOCK);
    }

    private static ConditionTools tools() {
        return new ConditionTools(45, null, null, "OPTIMAL", DATA);
    }

    @Test
    void structuredPatchIsReturnedWithModelOptionAndFencedInput() {
        FakeModel model = new FakeModel("""
                {"maxTravelMinutes":90,"maxTransfers":1,"excludeStationIds":["G1"],"purposeHint":"DINING_MEAL",
                 "notApplied":["날씨 이야기"]}""", 0);
        var r = agent(model, "k", true, 3000, 10).interpret("한 시간 반, 환승 한 번, 강남 빼고 고기", tools());
        assertThat(r).isPresent();
        var p = r.get().patch();
        assertThat(p.maxTravelMinutes()).isEqualTo(90);
        assertThat(p.maxTransfers()).isEqualTo(1);
        assertThat(p.excludeStationIds()).containsExactly("G1");
        assertThat(p.purposeHint()).isEqualTo("DINING_MEAL");
        assertThat(p.notApplied()).containsExactly("날씨 이야기");
        assertThat(model.last.getOptions().getModel()).isEqualTo("gpt-6-luna");
        assertThat(model.last.getOptions().getTemperature()).isEqualTo(0.0);
        // 지금 조건은 Tool 이 아니라 프롬프트로 (D-78), 사용자 글은 구분자 안에
        assertThat(model.last.getContents()).contains("<<<한 시간 반, 환승 한 번, 강남 빼고 고기>>>")
                .contains("[지금 조건] 최대 이동 45분 · 최대 환승 상관없음").contains("searchStations");
    }

    @Test
    void malformedAnswerIsEmpty() {
        assertThat(agent(new FakeModel("조건이 없어요", 0), "k", true, 3000, 10).interpret("아무 말", tools())).isEmpty();
    }

    @Test
    void disabledOrNoKeyDoesNotCallModel() {
        FakeModel model = new FakeModel("{}", 0);
        assertThat(agent(model, "k", false, 3000, 10).interpret("환승 없이", tools())).isEmpty();
        assertThat(agent(model, "", true, 3000, 10).interpret("환승 없이", tools())).isEmpty();
        assertThat(agent(model, "not-configured", true, 3000, 10).interpret("환승 없이", tools())).isEmpty();
        assertThat(model.calls).hasValue(0);
    }

    @Test
    void dailyCapStopsCalls() {
        FakeModel model = new FakeModel("{\"maxTransfers\":0}", 0);
        ConditionAgent a = agent(model, "k", true, 3000, 1);
        assertThat(a.interpret("환승 없이", tools())).isPresent();
        assertThat(a.interpret("환승 없이", tools())).isEmpty();
        assertThat(model.calls).hasValue(1);
    }

    @Test
    void slowModelTimesOut() {
        assertThat(agent(new FakeModel("{\"maxTransfers\":0}", 1500), "k", true, 200, 10)
                .interpret("환승 없이", tools())).isEmpty();
    }

    @Test
    void stationSearchTakesManyNamesAndCountsRepeatsWithoutCoordinates() {
        ConditionTools t = tools();
        AiRunLog.begin();
        var first = t.searchStations(List.of("강남역", "판타지"));
        var again = t.searchStations(List.of("강남"));
        AiRunLog.Run run = AiRunLog.end();
        assertThat(first.get("강남역")).containsExactly(new ConditionTools.StationMatch("G1", "강남", List.of("2호선")));
        assertThat(first.get("판타지")).isEmpty();
        assertThat(again.get("강남")).isEqualTo(first.get("강남역"));
        assertThat(run.duplicates()).isEqualTo(1);
        assertThat(run.tools()).containsExactly("searchStations", "searchStations", "searchStations");
    }

    @Test
    void scheduleContextAndTimeFieldsAreReadWithoutTools() {
        LocalDate today = LocalDate.of(2026, 12, 15);
        var schedule = new ConditionTools.ScheduleContext(today, "POLL",
                List.of(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 19), LocalDate.of(2026, 12, 20)), null,
                Map.of(LocalDate.of(2026, 12, 19), "종일 가능"), "22:00");
        FakeModel model = new FakeModel("""
                {"availability":[{"date":"2026-12-19","type":"RANGES","ranges":[{"start":"18:00","end":"24:00"}]}],
                 "homeBy":"23:00","notApplied":[]}""", 0);
        var r = agent(model, "k", true, 3000, 10).interpret("토요일 6시 이후, 11시까지 집",
                new ConditionTools(45, null, null, "OPTIMAL", DATA, schedule));
        assertThat(r).isPresent();
        var p = r.get().patch();
        assertThat(p.availability()).containsExactly(new ConditionAgent.DayPatch("2026-12-19", "RANGES",
                List.of(new ConditionAgent.RangePatch("18:00", "24:00"))));
        assertThat(p.homeBy()).isEqualTo("23:00");
        // 요일이 붙은 후보(지난 날짜 제외) · 내 응답 · 귀가 마감이 문맥으로 들어간다 (D-83). 모델 호출 1회
        assertThat(model.last.getContents())
                .contains("[오늘] 2026-12-15(화)")
                .contains("후보 날짜 2026-12-19(토), 2026-12-20(일) → 가능 시간을 넣을 수 있다")
                .doesNotContain("2026-12-14(월)")
                .contains("[내 가능 시간] 2026-12-19(토) 종일 가능 · 2026-12-20(일) 응답 없음")
                .contains("[귀가 마감] 22:00");
        assertThat(r.get().run().modelCalls()).isEqualTo(1);
    }

    @Test
    void closedScheduleTellsModelNotToFillAvailability() {
        LocalDate today = LocalDate.of(2026, 12, 15);
        var host = new ConditionTools.ScheduleContext(today, "HOST", List.of(), "2026-12-19(토) 18:00~21:00", Map.of(), null);
        assertThat(ConditionTools.scheduleContext(host)).contains("방장이 정함 2026-12-19(토) 18:00~21:00 → 가능 시간은 넣지 않는다")
                .contains("[귀가 마감] 없음").doesNotContain("[내 가능 시간]");
        var confirmed = new ConditionTools.ScheduleContext(today, "POLL", List.of(LocalDate.of(2026, 12, 20)),
                "2026-12-20(토) 18:00~21:00", Map.of(), null);
        assertThat(ConditionTools.scheduleContext(confirmed)).contains("시간 확정됨").contains("바꿀 수 없다");
        assertThat(ConditionTools.scheduleContext(ConditionTools.ScheduleContext.none(today)))
                .contains("시간을 정하지 않는 모임");
        assertThat(new ConditionTools.ScheduleContext(today, "POLL", List.of(LocalDate.of(2026, 12, 1)), null, Map.of(), null)
                .pollOpen()).isFalse();
    }

    @Test
    void repeatedPurposeListCallGetsStopNote() {
        AiRunLog.begin();
        assertThat(catalog.listPurposes().note()).isNull();
        assertThat(catalog.listPurposes().note()).isEqualTo(PurposeCatalogTool.REPEATED);
        assertThat(AiRunLog.end().duplicates()).isEqualTo(1);
    }

    @Test
    void runCountsModelCallsAsToolRoundsPlusOne() {
        AiRunLog.begin();
        AiRunLog.round();
        AiRunLog.round();
        assertThat(AiRunLog.end().modelCalls()).isEqualTo(3);
        AiRunLog.begin();
        assertThat(AiRunLog.end().modelCalls()).isEqualTo(1);
    }
}
