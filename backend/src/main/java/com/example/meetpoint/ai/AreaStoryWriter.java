package com.example.meetpoint.ai;

import com.example.meetpoint.area.DistrictProfile;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.purpose.GmsProperties;
import com.example.meetpoint.purpose.Subpurpose;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * 추천 카드 "이 상권은" 소개글 (12-19 개편, 상윤: 상권 DB 문장을 친구에게 소개하듯 + 해시태그).
 *
 * <ul>
 *   <li>입력은 우리 DB 의 상권 설명(공공 상가 데이터로 만든 문장)뿐이다. 클라이언트는 역(areaId)과 목적 code 만 보낸다 —
 *       아무 글이나 LLM 에 넣는 통로가 되지 않게.</li>
 *   <li>Client: {@link ChatClient}(GMS). Prompt: {@code prompts/area-story.st}. 구조화 출력 {@link StoryAnswer}.</li>
 *   <li>같은 역 · 목적은 서버 메모리에 한 번만 만든다 (우리 데이터라 저장해도 된다, 카카오 응답 아님).</li>
 *   <li>키 없음 · 하루 상한 · 시간 초과 · 형식 오류면 원래 설명 + 잘 맞는 목적 태그 (source RULE).</li>
 * </ul>
 */
@Component
public class AreaStoryWriter {

    /** @param source LLM(다시 씀) | RULE(원래 설명) */
    public record AreaStory(String name, String story, List<String> tags, String source) {
    }

    record StoryAnswer(String story, List<String> tags) {
    }

    private static final Logger log = LoggerFactory.getLogger(AreaStoryWriter.class);
    static final int MAX_STORY = 220;
    static final int MAX_TAGS = 5;
    /** 화면 요청 제한(10초)을 넘겨 기다리지 않는다 */
    private static final long MAX_WAIT_MS = 10_000;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final ExecutorService CALLS = Executors.newVirtualThreadPerTaskExecutor();

    private final GmsProperties props;
    private final Function<String, DistrictProfile> profiles;
    private final Function<DistrictInput, StoryAnswer> llm;
    private final Clock clock;
    private final Map<String, AreaStory> cache = new ConcurrentHashMap<>();
    private final AtomicInteger usedToday = new AtomicInteger();
    private volatile LocalDate day;

    record DistrictInput(String name, String purpose, String description) {
    }

    @Autowired
    public AreaStoryWriter(GmsProperties props, StationDataRepository stations, ChatClient.Builder chat,
                           @Value("classpath:prompts/area-story.st") Resource prompt) {
        this(props, id -> stations.get().profile(id), callLlm(chat.build(), SpringAiPurposeLlm.read(prompt)),
                Clock.system(SEOUL));
    }

    AreaStoryWriter(GmsProperties props, Function<String, DistrictProfile> profiles,
                    Function<DistrictInput, StoryAnswer> llm, Clock clock) {
        this.props = props;
        this.profiles = profiles;
        this.llm = llm;
        this.clock = clock;
    }

    private static Function<DistrictInput, StoryAnswer> callLlm(ChatClient chat, String system) {
        return in -> chat.prompt()
                .options(OpenAiChatOptions.builder().temperature(0.4))
                .system(system)
                .user("동네 이름: " + in.name() + "\n모임 목적: " + in.purpose() + "\n동네 설명: " + in.description())
                .call()
                .entity(StoryAnswer.class);
    }

    /** 역에 연결된 상권이 없으면 빈 값. */
    public Optional<AreaStory> write(String areaId, String purposeCode) {
        DistrictProfile p = profiles.apply(areaId);
        if (p == null || p.description() == null || p.description().isBlank()) {
            return Optional.empty();
        }
        String purpose = purposeLabel(purposeCode);
        String key = areaId + "|" + purpose;
        AreaStory hit = cache.get(key);
        if (hit != null) {
            return Optional.of(hit);
        }
        AreaStory fallback = new AreaStory(p.name(), p.description(), p.purposes() == null ? List.of()
                : p.purposes().stream().map(AreaStoryWriter::tag).filter(t -> !t.isEmpty()).toList(), "RULE");
        if (!props.configured() || !acquire()) {
            log.info("상권 소개글: LLM 을 부르지 않음 (설정 {} · 오늘 {}회)", props.configured(), usedToday.get());
            return Optional.of(fallback);
        }
        CompletableFuture<StoryAnswer> call = CompletableFuture.supplyAsync(() -> {
            AiRunLog.begin();
            try {
                return llm.apply(new DistrictInput(p.name(), purpose, p.description()));
            } finally {
                AiRunLog.end();
            }
        }, CALLS);
        try {
            AreaStory made = clean(p.name(), call.get(Math.min(props.timeoutMs() * 2L, MAX_WAIT_MS), TimeUnit.MILLISECONDS), p.description());
            if (made == null) {
                return Optional.of(fallback);
            }
            cache.put(key, made);
            return Optional.of(made);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.of(fallback);
        } catch (Exception e) {
            call.cancel(true);
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log.warn("상권 소개글: LLM 실패, 원문으로 ({}: {})", cause.getClass().getSimpleName(),
                    String.valueOf(cause.getMessage()).lines().findFirst().orElse("").substring(0,
                            Math.min(160, String.valueOf(cause.getMessage()).lines().findFirst().orElse("").length())));
            return Optional.of(fallback);
        }
    }

    /**
     * 길이 · 개수 맞추기. 글이 비면 null (원래 설명으로).
     * 모델이 원문에 없는 아쉬운 점("다만 카페는 조금 적어요")을 지어내는 일이 있어, 원문에 "아쉽" · "적은 편"이 없으면
     * 그런 문장을 뺀다. "~답니다"는 "~해요" 꼴로 맞춘다 (12-21 상윤: 존댓말 통일).
     */
    static AreaStory clean(String name, StoryAnswer a, String source) {
        if (a == null || a.story() == null || a.story().isBlank()) {
            return null;
        }
        String story = tone(a.story().strip()).replaceAll("\\s*·\\s*", ", ");
        boolean sourceHasWeakness = source != null && (source.contains("아쉽") || source.contains("적은 편"));
        if (!sourceHasWeakness) {
            String kept = Arrays.stream(story.split("(?<=[.!?])\\s+"))
                    .filter(sentence -> !(sentence.startsWith("다만") || sentence.contains("아쉬") || sentence.contains("조금 적")))
                    .map(sentence -> sentence.replaceAll(",? ?(하지만|지만) [^,.]*(적어요|아쉬워요)\\.?$", "요."))
                    .collect(java.util.stream.Collectors.joining(" "));
            if (!kept.isBlank()) {
                story = kept;
            }
        }
        if (story.length() > MAX_STORY) {
            int cut = story.lastIndexOf('.', MAX_STORY);
            story = cut > 40 ? story.substring(0, cut + 1) : story.substring(0, MAX_STORY);
        }
        List<String> tags = new ArrayList<>();
        for (String t : a.tags() == null ? List.<String>of() : a.tags()) {
            String c = tag(t);
            if (!c.isEmpty() && c.length() <= 10 && !tags.contains(c)) {
                tags.add(c);
            }
            if (tags.size() == MAX_TAGS) {
                break;
            }
        }
        return new AreaStory(name, story, tags, "LLM");
    }

    /** 반말 · 딱딱한 끝을 "~해요" 꼴로 */
    static String tone(String story) {
        return story.replace("좋답니다", "좋아요").replace("있답니다", "있어요").replace("많답니다", "많아요")
                .replace("이랍니다", "이에요").replace("답니다", "요").replace("습니다.", "어요.");
    }

    /** "#카페 골목" → "카페골목" */
    static String tag(String raw) {
        return raw == null ? "" : raw.replace("#", "").replace("·", "").replaceAll("\\s+", "").strip();
    }

    static String purposeLabel(String code) {
        // code(DINING_MEAL) 또는 화면 이름(식사) 둘 다 받는다. 목록에 없으면 친목
        return Arrays.stream(Subpurpose.values()).filter(s -> s.name().equals(code) || s.label().equals(code)).findFirst()
                .map(Subpurpose::label).orElse("친목");
    }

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
        return usedToday.incrementAndGet() <= props.dailyCap();
    }
}
