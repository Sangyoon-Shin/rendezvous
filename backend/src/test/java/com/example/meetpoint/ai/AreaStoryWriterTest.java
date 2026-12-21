package com.example.meetpoint.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.DistrictProfile;
import com.example.meetpoint.purpose.GmsProperties;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AreaStoryWriterTest {

    private static final DistrictProfile PROFILE = new DistrictProfile("을지로3가역 일대",
            "수도권에서 손꼽히는 큰 번화가라 갈 곳이 넉넉하다.", List.of("술자리", "카페·대화"));
    private static final GmsProperties ON = new GmsProperties("k", "http://x", "m", 3000, true, 10);
    private static final GmsProperties OFF = new GmsProperties("", "http://x", "m", 3000, true, 10);

    @Test
    void rewritesWithLlm_cleansTags_andCachesPerAreaAndPurpose() {
        AtomicInteger calls = new AtomicInteger();
        AreaStoryWriter w = new AreaStoryWriter(ON, id -> PROFILE, in -> {
            calls.incrementAndGet();
            assertThat(in.purpose()).isEqualTo("술자리");
            return new AreaStoryWriter.StoryAnswer("갈 곳이 넉넉한 큰 번화가예요.",
                    List.of("#술집 거리", "카페골목", "카페골목", "아주아주아주긴태그이름이에요"));
        }, Clock.systemUTC());

        AreaStoryWriter.AreaStory s = w.write("A1", "DRINKING_GENERAL").orElseThrow();
        assertThat(s.source()).isEqualTo("LLM");
        assertThat(s.tags()).containsExactly("술집거리", "카페골목");
        w.write("A1", "DRINKING_GENERAL");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void dropsInventedWeakness_andFixesTone() {
        AreaStoryWriter.AreaStory s = AreaStoryWriter.clean("종로3가역 일대", new AreaStoryWriter.StoryAnswer(
                "종로3가역 일대는 갈 곳이 넉넉해요. 술자리 모임에 아주 좋답니다. 다만 카페는 조금 적어요.", List.of("술집거리")),
                "큰 번화가라 갈 곳이 넉넉하고, 카페가 북촌로 쪽에 몰려 있다.");
        assertThat(s.story()).isEqualTo("종로3가역 일대는 갈 곳이 넉넉해요. 술자리 모임에 아주 좋아요.");

        AreaStoryWriter.AreaStory kept = AreaStoryWriter.clean("강남역 일대", new AreaStoryWriter.StoryAnswer(
                "강남역 일대는 카페가 많아요. 다만 술집은 조금 적어요.", List.of()), "다만 술집은 적은 편이라 술자리에는 아쉽다.");
        assertThat(kept.story()).endsWith("다만 술집은 조금 적어요.");
    }

    @Test
    void withoutKey_returnsOriginalDescription() {
        AreaStoryWriter w = new AreaStoryWriter(OFF, id -> PROFILE, in -> {
            throw new AssertionError("LLM 을 부르면 안 됨");
        }, Clock.systemUTC());
        AreaStoryWriter.AreaStory s = w.write("A1", null).orElseThrow();
        assertThat(s.source()).isEqualTo("RULE");
        assertThat(s.story()).isEqualTo(PROFILE.description());
        assertThat(s.tags()).containsExactly("술자리", "카페대화");
    }

    @Test
    void llmFailure_fallsBack_andNoDistrictIsEmpty() {
        AreaStoryWriter w = new AreaStoryWriter(ON, id -> "A1".equals(id) ? PROFILE : null, in -> {
            throw new IllegalStateException("boom");
        }, Clock.systemUTC());
        assertThat(w.write("A1", "DINING_MEAL").orElseThrow().source()).isEqualTo("RULE");
        assertThat(w.write("NONE", "DINING_MEAL")).isEmpty();
    }
}
