package com.example.meetpoint.purpose;

import com.example.meetpoint.purpose.CustomPurposeDictionary.Match;
import com.example.meetpoint.purpose.CustomPurposeDictionary.Theme;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * 직접 입력한 모임 목적 → 추천 기준 (D-40). 사전 → (사전에 없을 때만) LLM → 고른 버튼 목적 순.
 *
 * <p>입력 글은 해석에만 쓰고 저장·로그에 남기지 않는다. 추천 요청에는 해석 결과(목적·테마 코드·검색어)만 보낸다.
 */
@Service
public class PurposeInterpreter {

    public static final int MAX_TEXT = 40;
    /** 가게 검색어로 쓸 수 있는 글: 한글·영문·숫자·공백 1~20자 (요청 검증과 같은 규칙) */
    public static final String KEYWORD_REGEX = "[가-힣a-zA-Z0-9 ]{1,20}";
    private static final Pattern KEYWORD = Pattern.compile(KEYWORD_REGEX);
    /** 사전·LLM 모두 못 풀었을 때 입력을 그대로 검색어로 쓰는 최대 길이 (짧으면 업종 이름일 가능성이 높다) */
    private static final int FALLBACK_KEYWORD_MAX = 12;

    public enum Source {
        /** 사전 키워드로 해석 */
        DICTIONARY,
        /** 사전에 없어 LLM 으로 해석 */
        LLM,
        /** 해석하지 못해 고른 목적 그대로 (검색어만 입력에서) */
        FALLBACK
    }

    /**
     * @param purpose 순위에 쓰는 기본 목적
     * @param theme   업종 테마 (없으면 null)
     * @param keyword 가게 검색어 (없으면 null → 목적의 기본 검색만)
     */
    public record Interpretation(Subpurpose purpose, Theme theme, String keyword, Source source) {

        /** 화면 안내 문장. 원문은 넣지 않는다. */
        public String message() {
            String basis = theme != null ? theme.label() + " " + purpose.label() + " 기준" : purpose.label() + " 기준";
            String search = theme == null && keyword != null ? "으로 고르고 '" + keyword + "'" + ro(keyword) + " 가게를 찾을게요."
                    : "으로 찾을게요.";
            return switch (source) {
                case DICTIONARY -> basis + search;
                case LLM -> basis + search;   // AI 해석 표시는 화면 태그로
                case FALLBACK -> "정확히 맞는 기준이 없어 " + purpose.label() + " 기준으로 고르고, "
                        + (keyword != null ? "'" + keyword + "'" + ro(keyword) + " 가게를 찾을게요." : "목적에 맞는 가게를 보여 드릴게요.");
            };
        }
    }

    /** 받침이 있으면 "으로", 없거나 ㄹ 받침이면 "로" (영문·숫자는 "로"). */
    static String ro(String word) {
        char last = word.charAt(word.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) {
            return "로";
        }
        int finalConsonant = (last - 0xAC00) % 28;
        return finalConsonant == 0 || finalConsonant == 8 ? "로" : "으로";
    }

    private final CustomPurposeDictionary dictionary;
    private final PurposeLlm llm;

    public PurposeInterpreter(CustomPurposeDictionary dictionary, PurposeLlm llm) {
        this.dictionary = dictionary;
        this.llm = llm;
    }

    /**
     * @param text     사용자가 쓴 목적 (최대 {@link #MAX_TEXT}자)
     * @param selected 버튼으로 고른 목적 (해석하지 못하면 이것)
     */
    public Interpretation interpret(String text, Subpurpose selected) {
        String clean = clean(text);
        Subpurpose fallback = selected == null ? Subpurpose.SOCIAL_GENERAL : selected;
        if (clean.isEmpty()) {
            return new Interpretation(fallback, null, null, Source.FALLBACK);
        }
        Match m = dictionary.match(clean);
        if (m.any()) {
            Subpurpose purpose = m.purpose() != null ? m.purpose() : m.theme().base();
            return new Interpretation(purpose, m.theme(), m.theme() == null ? null : m.theme().searchKeywordOr(m.keyword()),
                    Source.DICTIONARY);
        }
        Optional<PurposeLlm.Answer> answer = llm == null ? Optional.empty() : llm.classify(clean);
        if (answer.isPresent()) {
            Interpretation fromLlm = validate(answer.get(), fallback);
            if (fromLlm != null) {
                return fromLlm;
            }
        }
        String keyword = clean.length() <= FALLBACK_KEYWORD_MAX && KEYWORD.matcher(clean).matches() ? clean : null;
        return new Interpretation(fallback, null, keyword, Source.FALLBACK);
    }

    /**
     * LLM 답에서 목록에 있는 값만 쓴다. 목적·테마 없이 검색어만 맞으면 고른 목적 + 그 검색어. 쓸 값이 하나도 없으면 null.
     */
    Interpretation validate(PurposeLlm.Answer a, Subpurpose fallback) {
        Subpurpose purpose = null;
        if (a.purpose() != null) {
            try {
                purpose = Subpurpose.valueOf(a.purpose());
            } catch (IllegalArgumentException ignored) {
                // 목록에 없는 값은 버린다
            }
        }
        Theme theme = dictionary.theme(a.theme()).orElse(null);
        String keyword = a.keyword() != null && KEYWORD.matcher(a.keyword()).matches() ? a.keyword().trim() : null;
        if (purpose == null && theme == null && keyword == null) {
            return null;
        }
        if (purpose == null) {
            purpose = theme != null ? theme.base() : fallback;
        }
        // 검색어가 사전 낱말이면 더 구체적인 검색어 쪽 테마를 따른다 (D-108):
        // 테마를 비워 두고 "공원" → 산책, 공원 / 한식 + "마라탕" → 중식, 마라
        Theme byKeyword = keyword == null ? null : dictionary.match(keyword).theme();
        if (byKeyword != null && (theme == null || byKeyword.base() == theme.base())) {
            theme = byKeyword;
        }
        // 놀거리 테마의 검색어는 사전 낱말일 때만 쓴다 (예: "실내 운동"은 헬스장까지 찾으므로 테마 대표 낱말로).
        // 먹는 테마는 사전에 없는 음식도 많아 AI 검색어를 그대로 쓴다 (예: 한식 + "감자탕", D-108)
        if (theme != null && (keyword == null || (byKeyword != theme && !isFood(theme)))) {
            keyword = theme.keywords().getFirst();
        }
        if (theme != null) {
            keyword = theme.searchKeywordOr(keyword);
        }
        return new Interpretation(purpose, theme, keyword, Source.LLM);
    }

    private static boolean isFood(Theme theme) {
        return theme.base() == Subpurpose.DINING_MEAL || theme.base() == Subpurpose.DRINKING_GENERAL;
    }

    /** 제어 문자를 빼고 앞뒤 공백을 다듬어 최대 길이로 자른다. */
    static String clean(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replaceAll("\\p{Cntrl}", " ").trim().replaceAll("\\s+", " ");
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
    }
}
