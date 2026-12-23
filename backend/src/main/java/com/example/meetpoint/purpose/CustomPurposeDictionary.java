package com.example.meetpoint.purpose;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 직접 입력한 모임 목적을 해석하는 키워드 사전 (D-40). 사전 파일은 {@code purpose/custom-purposes.json} 이며
 * 파이프라인(pipeline/places/theme_counts.py)이 같은 파일로 역별 업종 수를 센다.
 *
 * <p>규칙:
 * <ul>
 *   <li>두 글자 이상 키워드는 문장 안 어디든 (띄어쓰기를 빼고도) 찾는다. 한 글자 키워드(술·회·밥 등)는 낱말로 따로 있을 때만
 *       ("회 먹자", "술이랑") 찾는다. "회식"의 "회"처럼 다른 낱말 안에 든 것은 무시한다.</li>
 *   <li>키워드 바로 뒤에 "빼고·말고·없는" 같은 부정이 오면 그 키워드는 쓰지 않는다.</li>
 *   <li>여러 개가 맞으면 더 긴 키워드, 같으면 앞에 나온 것을 고른다.</li>
 *   <li>보조 테마(사전 "fallback": true, 예: 회식·단체)는 다른 테마가 하나도 맞지 않을 때만 쓴다.
 *       "회식 고기"는 고깃집 테마 + 술자리 목적, "회식"만 쓰면 회식·단체 테마 (D-49).</li>
 * </ul>
 */
@Component
public class CustomPurposeDictionary {

    static final String RESOURCE = "/purpose/custom-purposes.json";
    /** 한 글자 키워드 뒤에 붙어도 되는 조사·어미 */
    private static final Set<String> PARTICLES = Set.of("", "이", "가", "은", "는", "을", "를", "도", "만", "랑", "이랑",
            "하고", "로", "으로", "집", "먹자", "먹을", "먹기", "마시자", "마실", "마시기", "한잔", "모임", "자리", "약속");
    private static final int NEGATION_WINDOW = 4;

    /**
     * @param base       이 테마의 기본 목적 (목적 낱말이 따로 없을 때)
     * @param storeBasis 공공 상가 분류로 셀 수 있는지. false 면 순위에는 쓰지 않고 가게 검색에만 쓴다
     * @param small      공공 상가정보 소분류명
     * @param searchKeyword 카카오 장소 검색어 (없으면 맞은 사전 낱말). 예: 산책 → "공원"
     * @param searchRadius  장소 검색 반경 m (없으면 카드 기본 500m). 공원은 역에서 떨어져 있어 넓게 본다
     * @param weight        순위 A 에서 테마 백분위 비중 (없으면 0.5) [가설]
     * @param metricLabel   지표 이름 (없으면 "반경 500m {label}")
     * @param noun          검색 결과를 세는 말 (없으면 "가게"). 예: 공원은 "장소"
     * @param when          AI 가 이 테마를 고를 때 보는 설명 (D-108). 사전 찾기에는 쓰지 않는다
     */
    public record Theme(String code, String label, Subpurpose base, boolean storeBasis, List<String> small,
                        List<String> keywords, String searchKeyword, Integer searchRadius, Double weight,
                        String metricLabel, String noun, String when) {

        public Theme(String code, String label, Subpurpose base, boolean storeBasis, List<String> small,
                     List<String> keywords) {
            this(code, label, base, storeBasis, small, keywords, null, null, null, null, null, null);
        }

        /** 카카오 장소 검색어: 테마에 정한 말이 있으면 그것, 없으면 맞은 낱말 */
        public String searchKeywordOr(String matched) {
            return searchKeyword != null ? searchKeyword : matched;
        }

        public double weightOr(double fallback) {
            return weight != null ? weight : fallback;
        }

        public String metricLabelOrDefault() {
            return metricLabel != null ? metricLabel : "반경 500m " + label;
        }

        public String nounOrDefault() {
            return noun != null ? noun : "가게";
        }

        /** station_area_metric 의 가게 수 지표 코드 (반경 500m) */
        public String countMetric() {
            return "theme_" + code + "_500m";
        }

        /** 수도권 역 중 백분위 지표 코드. 조용한 곳 테마는 가게 수가 아니라 조용함 점수의 백분위 (D-48) */
        public String pctMetric() {
            return "theme_" + code + "_pct";
        }

        /** 조용한 곳 테마 (D-48): 반경 500m 술집·노래방·PC방 비율 % 지표 코드. 사전에 noisySmall 이 있는 테마만 값이 있다 */
        public String noisyPctMetric() {
            return "theme_" + code + "_noisy_pct";
        }
    }

    /**
     * @param theme   맞은 테마 (없으면 null)
     * @param keyword 테마에서 맞은 키워드 (가게 검색어)
     * @param purpose 목적 낱말로 맞은 목적 (없으면 null)
     */
    public record Match(Theme theme, String keyword, Subpurpose purpose) {

        public boolean any() {
            return theme != null || purpose != null;
        }
    }

    private final String version;
    private final List<String> negations;
    private final Map<Subpurpose, List<String>> purposeWords;
    private final Map<Subpurpose, String> purposeWhen = new EnumMap<>(Subpurpose.class);
    private final Map<String, Theme> themes;
    private final Set<String> fallbackThemes = new java.util.HashSet<>();

    public CustomPurposeDictionary() {
        this(load());
    }

    CustomPurposeDictionary(JsonNode root) {
        version = root.path("version").asString("");
        negations = new ArrayList<>();
        root.path("negations").forEach(n -> negations.add(compact(n.asString())));
        purposeWords = new EnumMap<>(Subpurpose.class);
        for (Subpurpose p : Subpurpose.values()) {
            List<String> words = new ArrayList<>();
            root.path("purposeWords").path(p.name()).forEach(n -> words.add(normalize(n.asString())));
            purposeWords.put(p, List.copyOf(words));
            String when = optText(root.path("purposeWhen"), p.name());
            if (when != null) {
                purposeWhen.put(p, when);
            }
        }
        themes = new LinkedHashMap<>();
        for (JsonNode t : root.path("themes")) {
            List<String> small = new ArrayList<>();
            t.path("small").forEach(n -> small.add(n.asString()));
            List<String> keywords = new ArrayList<>();
            t.path("keywords").forEach(n -> keywords.add(normalize(n.asString())));
            Theme theme = new Theme(t.path("code").asString(), t.path("label").asString(),
                    Subpurpose.valueOf(t.path("base").asString()), t.path("storeBasis").asBoolean(false),
                    List.copyOf(small), List.copyOf(keywords), optText(t, "searchKeyword"),
                    t.hasNonNull("searchRadius") ? t.get("searchRadius").asInt() : null,
                    t.hasNonNull("weight") ? t.get("weight").asDouble() : null,
                    optText(t, "metricLabel"), optText(t, "noun"), optText(t, "when"));
            themes.put(theme.code(), theme);
            if (t.path("fallback").asBoolean(false)) {
                fallbackThemes.add(theme.code());
            }
        }
    }

    private static String optText(JsonNode t, String field) {
        return t.hasNonNull(field) ? t.get(field).asString() : null;
    }

    private static JsonNode load() {
        try (InputStream in = CustomPurposeDictionary.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("사전 파일 없음: " + RESOURCE);
            }
            return JsonMapper.builder().build().readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException("사전 파일을 읽지 못함: " + RESOURCE, e);
        }
    }

    public String version() {
        return version;
    }

    public List<Theme> themes() {
        return List.copyOf(themes.values());
    }

    /** AI 가 이 목적을 고를 때 보는 설명 (D-108). 없으면 null. */
    public String purposeWhen(Subpurpose purpose) {
        return purposeWhen.get(purpose);
    }

    public Optional<Theme> theme(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(themes.get(code));
    }

    /** 사전으로 해석한다. 아무것도 맞지 않으면 {@link Match#any()} 가 false. */
    public Match match(String text) {
        String norm = normalize(text);
        Hit bestTheme = null;
        Hit bestFallback = null;
        for (Theme t : themes.values()) {
            boolean fallback = fallbackThemes.contains(t.code());
            for (String k : t.keywords()) {
                Hit h = find(norm, k, t);
                if (h != null && fallback && h.better(bestFallback)) {
                    bestFallback = h;
                } else if (h != null && !fallback && h.better(bestTheme)) {
                    bestTheme = h;
                }
            }
        }
        if (bestTheme == null) {
            bestTheme = bestFallback;
        }
        Hit bestPurpose = null;
        for (Map.Entry<Subpurpose, List<String>> e : purposeWords.entrySet()) {
            for (String k : e.getValue()) {
                Hit h = find(norm, k, e.getKey());
                if (h != null && h.better(bestPurpose)) {
                    bestPurpose = h;
                }
            }
        }
        return new Match(bestTheme == null ? null : (Theme) bestTheme.target,
                bestTheme == null ? null : bestTheme.keyword,
                bestPurpose == null ? null : (Subpurpose) bestPurpose.target);
    }

    private record Hit(String keyword, int position, Object target) {

        boolean better(Hit other) {
            return other == null || keyword.length() > other.keyword.length()
                    || (keyword.length() == other.keyword.length() && position < other.position);
        }
    }

    /** 부정되지 않은 첫 위치. 없으면 null. */
    private Hit find(String norm, String keyword, Object target) {
        if (keyword.isEmpty()) {
            return null;
        }
        if (keyword.length() == 1) {
            String[] tokens = norm.split(" ");
            int position = 0;
            for (int i = 0; i < tokens.length; i++) {
                String tok = tokens[i];
                if (tok.startsWith(keyword) && PARTICLES.contains(tok.substring(1))) {
                    String after = tok.substring(1) + String.join("", java.util.Arrays.copyOfRange(tokens, i + 1,
                            Math.min(tokens.length, i + 3)));
                    if (!negated(after)) {
                        return new Hit(keyword, position, target);
                    }
                }
                position += tok.length() + 1;
            }
            return null;
        }
        String flat = compact(norm);
        String key = compact(keyword);
        for (int at = flat.indexOf(key); at >= 0; at = flat.indexOf(key, at + 1)) {
            if (!negated(flat.substring(at + key.length()))) {
                return new Hit(keyword, at, target);
            }
        }
        return null;
    }

    private boolean negated(String after) {
        String window = compact(after);
        window = window.substring(0, Math.min(window.length(), NEGATION_WINDOW));
        for (String n : negations) {
            if (!n.isEmpty() && window.contains(n)) {
                return true;
            }
        }
        return false;
    }

    /** 소문자, 글자·숫자 외는 공백, 공백은 하나로. */
    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sb.append(Character.isLetterOrDigit(c) ? c : ' ');
        }
        return sb.toString().toLowerCase(Locale.ROOT).trim().replaceAll(" +", " ");
    }

    private static String compact(String s) {
        return s.replace(" ", "");
    }
}
