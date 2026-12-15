package com.example.meetpoint.ai;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * "더 하고 싶은 말" → 조건 패치 (W-7 1단계 specs/005-nl-conditions, 2단계 가능 시간 · 귀가 마감 specs/005-nl-conditions-2).
 *
 * <ul>
 *   <li>Client: ChatClient, 모델은 요청 옵션으로 {@code app.ai.conditions.model}(기본 gpt-6-luna, D-77).
 *       Prompt: {@code prompts/conditions.st} + 지금 조건({@link ConditionTools#context()}).
 *       Tool: 참여자별 {@link ConditionTools}(searchStations) + {@link PurposeCatalogTool}(listPurposes) —
 *       문장에 따라 필요한 것만, 필요하면 한 번에 함께 불린다 (D-78).</li>
 *   <li>답은 구조화 출력({@link ConditionPatch}). 범위 · 존재 검증은 호출자(ConditionService)가 한다.</li>
 *   <li>입력 원문은 이 호출에만 쓰고 저장 · 기록하지 않는다 (상윤 결정, 헌법 III).</li>
 *   <li>꺼짐 · 키 없음 · 하루 상한 · 시간 초과 · 형식 오류면 빈 값 (화면은 "직접 고쳐 주세요").</li>
 * </ul>
 */
@Component
public class ConditionAgent {

    /**
     * 구조화 출력. 말하지 않은 칸은 null.
     * availability · homeBy · clearHomeBy 는 2단계(W-7.2) — 날짜는 문맥의 후보 날짜, 시각은 "HH:mm".
     */
    public record ConditionPatch(Integer maxTravelMinutes, Integer maxTransfers, Boolean clearMaxTransfers,
                                 Integer maxWalkingMinutes, Boolean clearMaxWalkingMinutes, String preference,
                                 List<String> excludeStationIds, String purposeHint, List<DayPatch> availability,
                                 String homeBy, Boolean clearHomeBy, List<String> notApplied) {

        /** 1단계 칸만 (시간 칸 없음). */
        public ConditionPatch(Integer maxTravelMinutes, Integer maxTransfers, Boolean clearMaxTransfers,
                              Integer maxWalkingMinutes, Boolean clearMaxWalkingMinutes, String preference,
                              List<String> excludeStationIds, String purposeHint, List<String> notApplied) {
            this(maxTravelMinutes, maxTransfers, clearMaxTransfers, maxWalkingMinutes, clearMaxWalkingMinutes, preference,
                    excludeStationIds, purposeHint, null, null, null, notApplied);
        }
    }

    /** 한 날짜의 가능 시간. type: ALL_DAY(종일) | NONE(안 됨) | RANGES(ranges 의 구간들). */
    public record DayPatch(String date, String type, List<RangePatch> ranges) {
    }

    /** [start, end) "HH:mm", end 는 "24:00" 까지. */
    public record RangePatch(String start, String end) {
    }

    /** @param run 이 호출에서 불린 Tool · 모델 호출 수 (발표 · 평가용) */
    public record Result(ConditionPatch patch, AiRunLog.Run run) {
    }

    private static final Logger log = LoggerFactory.getLogger(ConditionAgent.class);
    private static final ExecutorService CALLS = Executors.newVirtualThreadPerTaskExecutor();

    private final ConditionsProperties props;
    private final String apiKey;
    private final ChatClient chat;
    private final PurposeCatalogTool catalog;
    private final String systemPrompt;
    private final Clock clock;
    private final AtomicInteger usedToday = new AtomicInteger();
    private volatile LocalDate day;

    @Autowired
    public ConditionAgent(ConditionsProperties props, @Value("${spring.ai.openai.api-key:}") String apiKey,
                          ChatClient.Builder chat, PurposeCatalogTool catalog,
                          @Value("classpath:prompts/conditions.st") Resource prompt) {
        this(props, apiKey, chat.build(), catalog, SpringAiPurposeLlm.read(prompt), Clock.system(ZoneId.of("Asia/Seoul")));
    }

    ConditionAgent(ConditionsProperties props, String apiKey, ChatClient chat, PurposeCatalogTool catalog,
                   String systemPrompt, Clock clock) {
        this.props = props;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.chat = chat;
        this.catalog = catalog;
        this.systemPrompt = systemPrompt;
        this.clock = clock;
    }

    public boolean available() {
        return props.enabled() && !apiKey.isEmpty() && !"not-configured".equals(apiKey) && props.dailyCap() > 0;
    }

    public Optional<Result> interpret(String text, ConditionTools tools) {
        if (!available() || !acquire()) {
            return Optional.empty();
        }
        long started = System.nanoTime();
        AtomicReference<AiRunLog.Handle> handle = new AtomicReference<>();
        CompletableFuture<Outcome> call = CompletableFuture.supplyAsync(() -> {
            handle.set(AiRunLog.begin());
            try {
                ConditionPatch p = chat.prompt()
                        .options(options())
                        .system(systemPrompt)
                        .user(tools.context() + "\n\n<<<" + text + ">>>")
                        .tools(tools, catalog)
                        .call()
                        .entity(ConditionPatch.class);
                return new Outcome(p, AiRunLog.end(), null);
            } catch (RuntimeException e) {
                log.warn("AI conditions call failed: {}", AiRunLog.safeMessage(e));
                return new Outcome(null, AiRunLog.end(), e.getClass().getSimpleName());
            }
        }, CALLS);
        try {
            Outcome r = call.get(props.timeoutMs(), TimeUnit.MILLISECONDS);
            long ms = (System.nanoTime() - started) / 1_000_000;
            if (r.patch() == null) {
                AiRunLog.record("conditions", r.run(), ms, "error:" + r.error());
                return Optional.empty();
            }
            AiRunLog.record("conditions", r.run(), ms, "ok");
            return Optional.of(new Result(r.patch(), r.run()));
        } catch (TimeoutException e) {
            call.cancel(true);
            // 시간 초과여도 그때까지 불린 Tool · 모델 호출 수는 남긴다 (느린 곳이 모델인지 Tool 인지 구분)
            AiRunLog.Handle h = handle.get();
            AiRunLog.record("conditions", h == null ? AiRunLog.Run.EMPTY : h.snapshot(), props.timeoutMs(), "timeout");
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            AiRunLog.record("conditions", AiRunLog.Run.EMPTY, (System.nanoTime() - started) / 1_000_000,
                    "error:" + e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private OpenAiChatOptions.Builder options() {
        OpenAiChatOptions.Builder b = OpenAiChatOptions.builder().model(props.model());
        if (props.reasoningEffort() != null && !props.reasoningEffort().isBlank()) {
            b.reasoningEffort(props.reasoningEffort().strip());
        }
        if (props.temperature() != null) {
            b.temperature(props.temperature());
        }
        return b;
    }

    private record Outcome(ConditionPatch patch, AiRunLog.Run run, String error) {
    }

    /** 하루 문장 수 상한 (app.ai.conditions.daily-cap, 서버 메모리). */
    private boolean acquire() {
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(day)) {
            synchronized (this) {
                if (!today.equals(day)) {
                    day = today;
                    usedToday.set(0);
                }
            }
        }
        if (usedToday.incrementAndGet() > props.dailyCap()) {
            log.warn("AI conditions skipped: daily cap {} reached", props.dailyCap());
            return false;
        }
        return true;
    }
}
