package com.example.meetpoint.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.GmsProperties;
import com.example.meetpoint.purpose.PurposeLlm;
import com.example.meetpoint.purpose.Subpurpose;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

/**
 * W-6 Spring AI 목적 해석 (specs/004-spring-ai US1 · US3). 실제 GMS 대신 고정 응답을 주는 가짜 ChatModel 로 확인한다
 * (헌법 VI: 자동 테스트는 외부 호출 없이). 실제 호출은 quickstart 수동 확인.
 */
class SpringAiPurposeLlmTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T03:00:00Z"), ZoneId.of("Asia/Seoul"));
    private final PurposeCatalogTool catalog = new PurposeCatalogTool(new CustomPurposeDictionary());

    /** 받은 프롬프트를 세고, 정해 둔 글로 답하는 가짜 모델. delayMs 만큼 늦게 답할 수 있다. */
    static final class FakeModel implements ChatModel {
        final AtomicInteger calls = new AtomicInteger();
        volatile Prompt last;
        private final String reply;
        private final long delayMs;

        FakeModel(String reply, long delayMs) {
            this.reply = reply;
            this.delayMs = delayMs;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            calls.incrementAndGet();
            last = prompt;
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
        }
    }

    private SpringAiPurposeLlm llm(FakeModel model, GmsProperties props) {
        String prompt = SpringAiPurposeLlm.read(new ClassPathResource("prompts/purpose-classify.st"));
        return new SpringAiPurposeLlm(props, ChatClient.builder(model).build(), catalog, prompt, CLOCK);
    }

    private static GmsProperties props(String key, int timeoutMs, int dailyCap) {
        return new GmsProperties(key, null, null, timeoutMs, true, dailyCap);
    }

    @Test
    void structuredAnswerIsReturnedAndInputIsFenced() {
        FakeModel model = new FakeModel("{\"purpose\":\"HOBBY_KARAOKE\",\"theme\":\"activity\",\"keyword\":\"방탈출\"}", 0);
        var answer = llm(model, props("k", 3000, 10)).classify("중세 갑옷 체험");
        assertThat(answer).contains(new PurposeLlm.Answer("HOBBY_KARAOKE", "activity", "방탈출"));
        // 사용자 글은 구분자 안에, 지시문은 프롬프트 파일 내용
        String sent = model.last.getContents();
        assertThat(sent).contains("<<<중세 갑옷 체험>>>").contains("listPurposes");
    }

    @Test
    void nullsAndBlankValuesBecomeNull() {
        FakeModel model = new FakeModel("{\"purpose\":null,\"theme\":\"\",\"keyword\":\"null\"}", 0);
        assertThat(llm(model, props("k", 3000, 10)).classify("x")).contains(new PurposeLlm.Answer(null, null, null));
    }

    @Test
    void malformedReplyGivesEmptyInsteadOfException() {
        FakeModel model = new FakeModel("이건 JSON 이 아니에요", 0);
        assertThat(llm(model, props("k", 3000, 10)).classify("x")).isEmpty();
    }

    @Test
    void noKeyMeansNoCall() {
        FakeModel model = new FakeModel("{}", 0);
        SpringAiPurposeLlm llm = llm(model, props("", 3000, 10));
        assertThat(llm.available()).isFalse();
        assertThat(llm.classify("x")).isEmpty();
        assertThat(model.calls).hasValue(0);
    }

    @Test
    void dailyCapStopsCalls() {
        FakeModel model = new FakeModel("{\"purpose\":\"DINING_MEAL\"}", 0);
        SpringAiPurposeLlm llm = llm(model, props("k", 3000, 2));
        assertThat(llm.classify("a")).isPresent();
        assertThat(llm.classify("b")).isPresent();
        assertThat(llm.classify("c")).isEmpty();
        assertThat(model.calls).hasValue(2);
    }

    @Test
    void slowReplyTimesOut() {
        FakeModel model = new FakeModel("{\"purpose\":\"DINING_MEAL\"}", 2000);
        long t0 = System.currentTimeMillis();
        assertThat(llm(model, props("k", 300, 10)).classify("x")).isEmpty();
        assertThat(System.currentTimeMillis() - t0).isLessThan(1500);
    }

    @Test
    void catalogToolListsEveryPurposeAndTheme() {
        var c = catalog.listPurposes();
        assertThat(c.purposes()).extracting(PurposeCatalogTool.Option::code)
                .containsExactlyInAnyOrder(java.util.Arrays.stream(Subpurpose.values()).map(Enum::name).toArray(String[]::new));
        assertThat(c.themes()).extracting(PurposeCatalogTool.ThemeOption::code)
                .containsExactlyInAnyOrderElementsOf(new CustomPurposeDictionary().themes().stream()
                        .map(CustomPurposeDictionary.Theme::code).toList());
        // 고르는 기준(when)이 빠진 항목이 없어야 한다 (D-108)
        assertThat(c.purposes()).allSatisfy(o -> assertThat(o.when()).as(o.code()).isNotBlank());
        assertThat(c.themes()).allSatisfy(o -> assertThat(o.when()).as(o.code()).isNotBlank());
    }
}
