package com.example.meetpoint.ai;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * "더 하고 싶은 말" Agent 의 Tool (W-7, specs/005-nl-conditions plan R1 · R2).
 * 요청마다 그 참여자에 묶어 새로 만든다 — Tool 이 "누구의" 조건인지 인자로 받지 않으므로 남의 조건을 볼 수 없다.
 * 좌표는 내보내지 않는다 (역 이름 · 노선만).
 */
public class ConditionTools {

    /** 참여자의 지금 조건. null 은 "상관없음". */
    public record MyConditions(int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, String preference,
                               List<String> preferenceOptions, String limits) {
    }

    public record StationMatch(String id, String name, List<String> lines) {
    }

    private final MyConditions mine;
    private final StationData stations;

    public ConditionTools(int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, String preference,
                          StationData stations) {
        this.mine = new MyConditions(maxTravelMinutes, maxTransfers, maxWalkingMinutes, preference,
                List.of("OPTIMAL(최적)", "SUBWAY_FIRST(지하철 우선)", "BUS_FIRST(버스 우선)", "MIN_TRANSFER(최소 환승)"),
                "최대 이동 10~180분, 환승 0~5회, 도보 0~60분");
        this.stations = stations;
    }

    @Tool(name = "getMyConditions", description = """
            이 참여자가 지금 저장해 둔 이동 조건을 돌려준다: 최대 이동시간(분), 최대 환승(null 은 상관없음),
            최대 도보(분, null 은 상관없음), 교통 선호와 고를 수 있는 선호 값, 허용 범위.
            조건을 바꾸기 전에 지금 값을 확인할 때 쓴다.""")
    public MyConditions getMyConditions() {
        AiRunLog.tool("getMyConditions");
        return mine;
    }

    @Tool(name = "searchStation", description = """
            수도권 지하철역 이름으로 역을 찾아 id · 이름 · 노선을 최대 3개 돌려준다.
            사용자가 특정 역이나 동네를 빼 달라고 하면 그 이름으로 찾아 id 를 확인한다. 찾지 못하면 빈 목록이다.""")
    public List<StationMatch> searchStation(@ToolParam(description = "역 이름 또는 동네 이름 (예: 강남, 홍대입구)") String name) {
        AiRunLog.tool("searchStation");
        return search(stations, name);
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

    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if (t.endsWith("역") && t.length() > 1) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }
}
