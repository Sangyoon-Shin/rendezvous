package com.example.meetpoint.ai;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * "더 하고 싶은 말" Agent 의 Tool 과 문맥 (W-7, specs/005-nl-conditions plan R1 · R2).
 * 요청마다 그 참여자에 묶어 새로 만든다 — "누구의" 조건인지 인자로 받지 않으므로 남의 조건을 볼 수 없다.
 * 좌표는 내보내지 않는다 (역 이름 · 노선만).
 *
 * <p>지금 조건은 문장마다 꼭 필요해서 Tool 이 아니라 {@link #context()} 로 프롬프트에 넣는다.
 * Tool 은 문장에 따라 필요할 때만 부르는 것(역 검색)만 둔다. 이렇게 Tool 왕복 1회를 줄였다 (D-78, tools/ai-eval).
 */
public class ConditionTools {

    public record StationMatch(String id, String name, List<String> lines) {
    }

    private static final String PREFERENCES = "OPTIMAL(최적), SUBWAY_FIRST(지하철 우선), BUS_FIRST(버스 우선), MIN_TRANSFER(최소 환승)";

    private final int maxTravelMinutes;
    private final Integer maxTransfers;
    private final Integer maxWalkingMinutes;
    private final String preference;
    private final StationData stations;
    /** 이 요청에서 이미 찾은 역 이름 → 결과 (같은 이름을 다시 찾으면 그대로 돌려주고 중복으로 기록) */
    private final Map<String, List<StationMatch>> searched = new HashMap<>();

    public ConditionTools(int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, String preference,
                          StationData stations) {
        this.maxTravelMinutes = maxTravelMinutes;
        this.maxTransfers = maxTransfers;
        this.maxWalkingMinutes = maxWalkingMinutes;
        this.preference = preference;
        this.stations = stations;
    }

    /** 프롬프트에 넣는 지금 조건 · 허용 범위 (사용자 글이 아니라 DB 값이라 구분자 밖에 둔다). */
    public String context() {
        return "[지금 조건] 최대 이동 " + maxTravelMinutes + "분 · 최대 환승 " + orAny(maxTransfers, "회")
                + " · 최대 도보 " + orAny(maxWalkingMinutes, "분") + " · 교통 선호 " + (preference == null ? "OPTIMAL" : preference)
                + "\n[고를 수 있는 교통 선호] " + PREFERENCES
                + "\n[허용 범위] 최대 이동 10~180분, 환승 0~5회, 도보 0~60분";
    }

    private static String orAny(Integer v, String unit) {
        return v == null ? "상관없음" : v + unit;
    }

    @Tool(name = "searchStations", description = """
            수도권 지하철역을 이름으로 찾는다. 빼 달라는 역 · 동네 이름을 한 번에 모두 넣는다.
            이름마다 id · 이름 · 노선을 최대 3개 돌려준다. 이름이 정확히 같은 역이 있으면 그 역만 돌려준다. 못 찾으면 빈 목록.""")
    public Map<String, List<StationMatch>> searchStations(
            @ToolParam(description = "역 또는 동네 이름만 담은 목록 (예: [\"강남\", \"홍대입구\"]). '쪽 · 근처' 같은 말은 빼고 넣는다")
            List<String> names) {
        Map<String, List<StationMatch>> out = new LinkedHashMap<>();
        for (String name : names == null ? List.<String>of() : names) {
            String key = normalize(name);
            if (AiRunLog.tool("searchStations", key)) {
                out.put(name, searched.get(key));
                continue;
            }
            List<StationMatch> found = search(stations, name);
            searched.put(key, found);
            out.put(name, found);
        }
        return out;
    }

    /**
     * 이름이 정확히 같은 역이 있으면 그 역만, 없으면 앞부분 일치 → 포함 순으로 최대 3개. "역"과 공백은 무시한다.
     * ("잠실"을 빼 달라는데 잠실나루 · 잠실새내까지 빼지 않도록, 2026-12-11 예문 확인)
     */
    public static List<StationMatch> search(StationData stations, String name) {
        String q = normalize(name);
        if (q.isEmpty() || stations == null || stations.areas() == null) {
            return List.of();
        }
        List<StationMatch> exact = stations.areas().values().stream()
                .filter(a -> normalize(a.name()).equals(q) || normalize(baseName(a.name())).equals(q))
                .sorted(Comparator.comparing(StationArea::name))
                .map(a -> new StationMatch(a.id(), a.name(), a.lines()))
                .toList();
        if (!exact.isEmpty()) {
            return exact;
        }
        return stations.areas().values().stream()
                .filter(a -> normalize(a.name()).contains(q))
                .sorted(Comparator.comparingInt((StationArea a) -> rank(normalize(a.name()), q)).thenComparing(StationArea::name))
                .limit(3)
                .map(a -> new StationMatch(a.id(), a.name(), a.lines()))
                .toList();
    }

    private static int rank(String name, String q) {
        return name.equals(q) ? 0 : name.startsWith(q) ? 1 : 2;
    }

    /** "잠실(송파구청)" → "잠실" (괄호 안 부역명 떼기). */
    static String baseName(String s) {
        return s == null ? "" : s.replaceAll("\\(.*\\)", "");
    }

    /**
     * 비교용 이름: 공백 · 끝의 "역"을 떼고, 모델이 함께 넘기는 "쪽 · 근처 · 부근 · 일대 · 주변"도 뗀다
     * ("강남 쪽" 으로 찾아 빈 결과가 나오던 문제, 2026-12-11 평가 세트 S01).
     */
    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT).replaceAll("(쪽|근처|부근|일대|주변|방면)+$", "");
        if (t.endsWith("역") && t.length() > 1) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }
}
