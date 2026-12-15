package com.example.meetpoint.ai;

import com.example.meetpoint.purpose.GmsProperties;
import com.example.meetpoint.purpose.PurposeLlm;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * 사전에 없는 직접 입력 목적을 Spring AI 로 해석한다 (W-6, specs/004-spring-ai, D-40 의 GmsPurposeLlm 을 대체).
 *
 * <ul>
 *   <li>Client: {@link ChatClient} (GMS, OpenAI 호환). Prompt: {@code prompts/purpose-classify.st}.
 *       Tool: {@link PurposeCatalogTool#listPurposes()} — 목록은 Tool 로 확인한다.</li>
 *   <li>답은 구조화 출력({@link PurposeAnswer})으로 받고, 값 검증은 호출자(PurposeInterpreter)가 한다.</li>
 *   <li>입력 글은 이 호출에만 쓰고 로그 · DB 에 남기지 않는다. 구분자 안에 넣고 지시문에서 그 안의 지시를 따르지 말라고 한다.</li>
 *   <li>키 없음 · 사용 안 함 · 하루 상한 · 시간 초과 · 형식 오류면 빈 값 (호출자가 기본 목적으로 대체).</li>
 * </ul>
 */
@Component
public class SpringAiPurposeLlm implements PurposeLlm {

    /** 구조화 출력 형식. 모두 비어 있을 수 있다. */
    public record PurposeAnswer(String purpose, String theme, String keyword) {
    }

    private static final Logger log = LoggerFactory.getLogger(SpringAiPurposeLlm.class);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final ExecutorService CALLS = Executors.newVirtualThreadPerTaskExecutor();

    private final GmsProperties props;
    private final ChatClient chat;
    private final PurposeCatalogTool catalog;
    private final String systemPrompt;
    private final Clock clock;
    private final AtomicInteger usedToday = new AtomicInteger();
    private volatile LocalDate day;

    @Autowired
    public SpringAiPurposeLlm(GmsProperties props, ChatClient.Builder chat, PurposeCatalogTool catalog,
                              @Value("classpath:prompts/purpose-classify.st") Resource prompt) {
        this(props, chat.build(), catalog, read(prompt), Clock.system(SEOUL));
    }

    SpringAiPurposeLlm(GmsProperties props, ChatClient chat, PurposeCatalogTool catalog, String systemPrompt,
                       Clock clock) {
        this.props = props;
        this.chat = chat;
        this.catalog = catalog;
        this.systemPrompt = systemPrompt;
        this.clock = clock;
    }

    @Override
    public boolean available() {
        return props.configured();
    }

    @Override
    public Optional<Answer> classify(String text) {
        if (!available() || !acquire()) {
            return Optional.empty();
        }
        long started = System.nanoTime();
        CompletableFuture<Result> call = CompletableFuture.supplyAsync(() -> {
            AiRunLog.begin();
            try {
                PurposeAnswer a = chat.prompt()
                        .options(OpenAiChatOptions.builder().temperature(0.0))
                        .system(systemPrompt)
                        .user("<<<" + text + ">>>")
                        .tools(catalog)
                        .call()
                        .entity(PurposeAnswer.class);
                return new Result(a, AiRunLog.end());
            } catch (RuntimeException e) {
                return new Result(null, AiRunLog.end(), e.getClass().getSimpleName());
            }
        }, CALLS);
        try {
            Result r = call.get(props.timeoutMs(), TimeUnit.MILLISECONDS);
            long ms = (System.nanoTime() - started) / 1_000_000;
            if (r.answer() == null) {
                AiRunLog.record("purpose", r.run(), ms, "error:" + r.error());
                return Optional.empty();
            }
            AiRunLog.record("purpose", r.run(), ms, "ok");
            return Optional.of(new Answer(blankToNull(r.answer().purpose()), blankToNull(r.answer().theme()),
                    blankToNull(r.answer().keyword())));
        } catch (TimeoutException e) {
            call.cancel(true);
            AiRunLog.record("purpose", AiRunLog.Run.EMPTY, props.timeoutMs(), "timeout");
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            AiRunLog.record("purpose", AiRunLog.Run.EMPTY, (System.nanoTime() - started) / 1_000_000,
                    "error:" + e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private record Result(PurposeAnswer answer, AiRunLog.Run run, String error) {
        Result(PurposeAnswer answer, AiRunLog.Run run) {
            this(answer, run, null);
        }
    }

    /** 하루 호출 상한 (app.gms.daily-cap, 서버 메모리). */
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
            log.warn("AI purpose classify skipped: daily cap {} reached", props.dailyCap());
            return false;
        }
        return true;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() || "null".equalsIgnoreCase(s.strip()) ? null : s.strip();
    }

    static String read(Resource prompt) {
        try {
            return prompt.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("프롬프트 파일을 읽지 못했습니다: " + prompt.getDescription(), e);
        }
    }
}
