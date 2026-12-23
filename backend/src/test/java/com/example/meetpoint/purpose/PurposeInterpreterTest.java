package com.example.meetpoint.purpose;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.purpose.PurposeInterpreter.Interpretation;
import com.example.meetpoint.purpose.PurposeInterpreter.Source;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** 직접 입력 목적 해석 (D-40): 사전 우선, 사전에 없을 때만 LLM, 둘 다 안 되면 고른 목적. */
class PurposeInterpreterTest {

    private final CustomPurposeDictionary dictionary = new CustomPurposeDictionary();
    private final AtomicInteger llmCalls = new AtomicInteger();

    private PurposeInterpreter withLlm(PurposeLlm.Answer answer) {
        return new PurposeInterpreter(dictionary, new PurposeLlm() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public Optional<Answer> classify(String text) {
                llmCalls.incrementAndGet();
                return Optional.ofNullable(answer);
            }
        });
    }

    private Interpretation dict(String text) {
        return withLlm(null).interpret(text, Subpurpose.CAFE_TALK);
    }

    @Test
    void walkThemeSearchesParksWhateverWordMatched() {
        for (String text : new String[] {"한강 산책", "공원에서 피크닉", "돗자리 펴고 놀자"}) {
            Interpretation i = dict(text);
            assertThat(i.theme().code()).as(text).isEqualTo("walk");
            assertThat(i.keyword()).as(text).isEqualTo("공원");
            assertThat(i.theme().searchRadius()).isEqualTo(1000);
            assertThat(i.theme().weightOr(0.5)).isEqualTo(0.7);
        }
        Interpretation llm = withLlm(new PurposeLlm.Answer(null, "walk", "강변")).interpret("물가 걷고 싶어", Subpurpose.CAFE_TALK);
        assertThat(llm.theme().code()).isEqualTo("walk");
        assertThat(llm.keyword()).isEqualTo("공원");
    }

    @Test
    void dateThemeLooksForQuietPlacesAndSearchesBlindDateSpots() {
        for (String text : new String[] {"소개팅", "주말에 데이트", "조용한 곳에서 얘기"}) {
            Interpretation i = dict(text);
            assertThat(i.theme().code()).as(text).isEqualTo("date");
            assertThat(i.keyword()).as(text).isEqualTo("소개팅");
            assertThat(i.theme().weightOr(0.5)).isEqualTo(0.7);
            assertThat(i.theme().noisyPctMetric()).isEqualTo("theme_date_noisy_pct");
        }
        assertThat(dict("소개팅").purpose()).isEqualTo(Subpurpose.CAFE_TALK);
        Interpretation bar = dict("조용한 술집");      // 목적 낱말이 있으면 그 목적에 조용한 곳 기준
        assertThat(bar.purpose()).isEqualTo(Subpurpose.DRINKING_GENERAL);
        assertThat(bar.theme().code()).isEqualTo("date");
        assertThat(dict("분위기 좋은 와인바").theme().code()).isEqualTo("pub");
    }

    @Test
    void dictionaryFindsThemeAndItsBasePurpose() {
        Interpretation i = dict("삼겹살 먹자");
        assertThat(i.source()).isEqualTo(Source.DICTIONARY);
        assertThat(i.theme().code()).isEqualTo("meat");
        assertThat(i.purpose()).isEqualTo(Subpurpose.DINING_MEAL);
        assertThat(i.keyword()).isEqualTo("삼겹살");
        assertThat(llmCalls.get()).isZero();
    }

    @Test
    void purposeWordOverridesThemeBase() {
        Interpretation i = dict("회식 고기");
        assertThat(i.theme().code()).isEqualTo("meat");
        assertThat(i.purpose()).isEqualTo(Subpurpose.DRINKING_GENERAL);
    }

    @Test
    void groupThemeOnlyWhenNoOtherThemeMatches() {
        for (String text : new String[] {"회식", "팀 송년회", "단체석 있는 곳"}) {
            Interpretation i = dict(text);
            assertThat(i.theme().code()).as(text).isEqualTo("group");
            assertThat(i.keyword()).as(text).isEqualTo("회식");
            assertThat(i.purpose()).as(text).isEqualTo(Subpurpose.DRINKING_GENERAL);
        }
        assertThat(dict("회식 삼겹살").theme().code()).isEqualTo("meat");      // 업종을 말하면 그 업종
        assertThat(dict("단체로 중식").theme().code()).isEqualTo("chinese");
    }

    @Test
    void singleCharKeywordOnlyAsItsOwnWord() {
        assertThat(dict("회식").theme().code()).isEqualTo("group");    // "회식"의 "회"는 회(seafood)가 아님
        assertThat(dict("회식").purpose()).isEqualTo(Subpurpose.DRINKING_GENERAL);
        assertThat(dict("회 먹을 사람").theme().code()).isEqualTo("seafood");
        assertThat(dict("술이랑 노래").purpose()).isEqualTo(Subpurpose.DRINKING_GENERAL);
    }

    @Test
    void negatedKeywordIsSkipped() {
        Interpretation i = dict("술 빼고 밥");
        assertThat(i.purpose()).isEqualTo(Subpurpose.DINING_MEAL);
        assertThat(dict("고기 말고 파스타").theme().code()).isEqualTo("western");
    }

    @Test
    void longerKeywordWinsAndSpacingIgnored() {
        assertThat(dict("코인 노래방").keyword()).isEqualTo("코인노래방");
        assertThat(dict("와인바 가자").theme().code()).isEqualTo("pub");
        assertThat(dict("PC방에서 게임").theme().code()).isEqualTo("game");
    }

    @Test
    void llmOnlyWhenDictionaryMissesAndOnlyListedValues() {
        Interpretation i = withLlm(new PurposeLlm.Answer("SOCIAL_GENERAL", "activity", "방탈출 카페"))
                .interpret("머리 쓰는 놀이", Subpurpose.DINING_MEAL);
        assertThat(i.source()).isEqualTo(Source.LLM);
        assertThat(i.theme().code()).isEqualTo("activity");
        assertThat(i.keyword()).isEqualTo("방탈출 카페");
        assertThat(llmCalls.get()).isEqualTo(1);

        Interpretation bad = withLlm(new PurposeLlm.Answer("HACK", "drop table", "<script>"))
                .interpret("아무거나 해 줘", Subpurpose.DINING_MEAL);
        assertThat(bad.source()).isEqualTo(Source.FALLBACK);
        assertThat(bad.purpose()).isEqualTo(Subpurpose.DINING_MEAL);
        assertThat(bad.theme()).isNull();

        Interpretation keywordFromTheme = withLlm(new PurposeLlm.Answer(null, "golf", "골프!!"))
                .interpret("필드 대신 실내에서", Subpurpose.DINING_MEAL);
        assertThat(keywordFromTheme.purpose()).isEqualTo(Subpurpose.SOCIAL_GENERAL);
        assertThat(keywordFromTheme.keyword()).isEqualTo("스크린골프");
    }

    @Test
    void llmKeywordOutsideThemeIsReplacedByThemeWord() {
        Interpretation i = withLlm(new PurposeLlm.Answer("SOCIAL_GENERAL", "sports", "실내 운동"))
                .interpret("비 오는 날 몸 쓰는 거", Subpurpose.DINING_MEAL);
        assertThat(i.theme().code()).isEqualTo("sports");
        assertThat(i.keyword()).isEqualTo("당구");
        Interpretation inTheme = withLlm(new PurposeLlm.Answer("SOCIAL_GENERAL", "sports", "볼링"))
                .interpret("비 오는 날 몸 쓰는 거", Subpurpose.DINING_MEAL);
        assertThat(inTheme.keyword()).isEqualTo("볼링");
    }

    /** 검색어가 같은 목적의 다른 테마 낱말이면 그 테마로 옮긴다 (D-108). 예전에는 "마라탕"이 "한정식"으로 바뀌었다. */
    @Test
    void llmKeywordOfSiblingThemeMovesTheme() {
        Interpretation spicy = withLlm(new PurposeLlm.Answer("DINING_MEAL", "korean", "마라탕"))
                .interpret("매운 거 먹고 싶어", Subpurpose.SOCIAL_GENERAL);
        assertThat(spicy.theme().code()).isEqualTo("chinese");
        assertThat(spicy.keyword()).isEqualTo("마라탕");
        // 기본 목적이 다른 테마로는 옮기지 않는다
        Interpretation other = withLlm(new PurposeLlm.Answer("SOCIAL_GENERAL", "sports", "마라탕"))
                .interpret("몸 풀고 싶어", Subpurpose.SOCIAL_GENERAL);
        assertThat(other.theme().code()).isEqualTo("sports");
        assertThat(other.keyword()).isEqualTo("당구");
        // 사전에 없는 음식은 AI 검색어 그대로, 검색어가 없으면 테마의 대표 낱말
        assertThat(withLlm(new PurposeLlm.Answer("DINING_MEAL", "korean", "감자탕"))
                .interpret("뜨끈한 국물", Subpurpose.SOCIAL_GENERAL).keyword()).isEqualTo("감자탕");
        assertThat(withLlm(new PurposeLlm.Answer("DINING_MEAL", "korean", null))
                .interpret("엄마 손맛", Subpurpose.SOCIAL_GENERAL).keyword()).isEqualTo("한식");
        // 테마를 비워 두어도 검색어가 사전 낱말이면 그 테마로
        Interpretation park = withLlm(new PurposeLlm.Answer("SOCIAL_GENERAL", null, "산책"))
                .interpret("바람 쐬고 싶다", Subpurpose.SOCIAL_GENERAL);
        assertThat(park.theme().code()).isEqualTo("walk");
        assertThat(park.keyword()).isEqualTo("공원");
    }

    /** "게임"만으로는 PC방인지 보드게임인지 알 수 없어 AI 에 맡긴다 (D-108). */
    @Test
    void plainGameIsLeftToLlm() {
        Interpretation i = withLlm(new PurposeLlm.Answer("HOBBY_BOARDGAME", "activity", "방탈출"))
                .interpret("머리 쓰는 게임 하고 싶어", Subpurpose.SOCIAL_GENERAL);
        assertThat(i.source()).isEqualTo(Source.LLM);
        assertThat(i.purpose()).isEqualTo(Subpurpose.HOBBY_BOARDGAME);
        assertThat(dict("보드게임 하자").theme().code()).isEqualTo("activity");
    }

    @Test
    void llmKeywordOnlyKeepsSelectedPurposeWithThatKeyword() {
        Interpretation i = withLlm(new PurposeLlm.Answer(null, null, "만화방"))
                .interpret("만화 보면서 쉴 곳", Subpurpose.CAFE_TALK);
        assertThat(i.source()).isEqualTo(Source.LLM);
        assertThat(i.purpose()).isEqualTo(Subpurpose.CAFE_TALK);
        assertThat(i.theme()).isNull();
        assertThat(i.keyword()).isEqualTo("만화방");
        assertThat(i.message()).isEqualTo("카페, 대화 기준으로 고르고 '만화방'으로 가게를 찾을게요.");
        // 검색어가 사전 낱말이면 고른 목적은 그대로 두고 그 업종 테마만 더한다 (D-108)
        Interpretation study = withLlm(new PurposeLlm.Answer(null, null, "독서실"))
                .interpret("조용히 책 읽을 곳", Subpurpose.CAFE_TALK);
        assertThat(study.purpose()).isEqualTo(Subpurpose.CAFE_TALK);
        assertThat(study.theme().code()).isEqualTo("study");
        assertThat(study.keyword()).isEqualTo("독서실");
        assertThat(withLlm(new PurposeLlm.Answer(null, null, null)).interpret("아무 말", Subpurpose.CAFE_TALK)
                .source()).isEqualTo(Source.FALLBACK);
    }

    @Test
    void particleFollowsLastSyllable() {
        assertThat(PurposeInterpreter.ro("독서실")).isEqualTo("로");     // ㄹ 받침
        assertThat(PurposeInterpreter.ro("클라이밍")).isEqualTo("으로");
        assertThat(PurposeInterpreter.ro("카페")).isEqualTo("로");
        assertThat(PurposeInterpreter.ro("vr")).isEqualTo("로");
    }

    @Test
    void fallbackUsesSelectedPurposeAndShortTextAsKeyword() {
        PurposeInterpreter none = new PurposeInterpreter(dictionary, null);
        Interpretation shortText = none.interpret("클라이밍", Subpurpose.SOCIAL_GENERAL);
        assertThat(shortText.source()).isEqualTo(Source.FALLBACK);
        assertThat(shortText.keyword()).isEqualTo("클라이밍");
        assertThat(shortText.message()).contains("친목 기준").contains("'클라이밍'으로");
        Interpretation longText = none.interpret("오랜만에 다 같이 모여서 근황 나누기 좋은 곳", Subpurpose.CAFE_TALK);
        assertThat(longText.keyword()).isNull();
        assertThat(longText.purpose()).isEqualTo(Subpurpose.CAFE_TALK);
    }

    @Test
    void textIsTrimmedAndCut() {
        assertThat(PurposeInterpreter.clean(" a\u0000b\n ")).isEqualTo("a b");
        assertThat(PurposeInterpreter.clean("가".repeat(60))).hasSize(PurposeInterpreter.MAX_TEXT);
    }

    @Test
    void gmsNotConfiguredWithoutKey() {
        var props = new GmsProperties("", null, null, 0, true, 200);
        assertThat(props.configured()).isFalse();
        assertThat(new GmsProperties("k", null, null, 0, false, 200).configured()).isFalse();
        assertThat(new GmsProperties("k", null, null, 0, true, 200).configured()).isTrue();
    }
}
