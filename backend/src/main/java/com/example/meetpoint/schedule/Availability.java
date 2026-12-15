package com.example.meetpoint.schedule;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 참여자 한 명의 날짜별 가능 시간 (specs/003-schedule research R3 · R4, data-model "availability 모양").
 * 시각은 자정부터의 분(30의 배수, 끝은 1440 = 24:00 까지)이다. 검증 · 합치기 · 저장 형식(JSON) 변환을 한곳에 둔다.
 */
public final class Availability {

    /** 30분 칸 (FR-015) */
    public static final int SLOT_MINUTES = 30;
    public static final int DAY_MINUTES = 24 * 60;
    /** 하루 구간 최대 개수 (합친 뒤) [가설] (FR-009, D-80). 드래그로 칠하면 띄엄띄엄 생기기 쉬워 6개 */
    public static final int MAX_RANGES = 6;
    /** 합치기 전 요청 구간 최대 개수 (하루 30분 칸 수) */
    private static final int MAX_INPUT_RANGES = DAY_MINUTES / SLOT_MINUTES;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Availability() {
    }

    public enum Kind {
        /** 시간 구간 1 ~ 6개 */
        RANGES,
        /** 종일 가능 */
        ALL_DAY,
        /** 안 됨 */
        NONE
    }

    /** [start, end) 분. */
    public record Range(int start, int end) {

        public boolean covers(int from, int to) {
            return start <= from && to <= end;
        }
    }

    /** 한 날짜의 응답. kind 가 RANGES 일 때만 ranges 가 있다. */
    public record Day(Kind kind, List<Range> ranges) {

        public Day {
            ranges = ranges == null ? List.of() : List.copyOf(ranges);
        }

        public static Day allDay() {
            return new Day(Kind.ALL_DAY, List.of());
        }

        public static Day none() {
            return new Day(Kind.NONE, List.of());
        }

        public static Day ranges(Range... rs) {
            return new Day(Kind.RANGES, List.of(rs));
        }

        /** [from, to) 전체가 가능한가. */
        public boolean covers(int from, int to) {
            return switch (kind) {
                case ALL_DAY -> true;
                case NONE -> false;
                case RANGES -> ranges.stream().anyMatch(r -> r.covers(from, to));
            };
        }
    }

    // ------------------------------------------------------------ 검증 · 합치기

    /**
     * 저장할 응답을 검증하고 정리한다: 후보 날짜만, (합친 뒤) 구간 1 ~ 6개, 30분 단위, 같은 날 안, 겹치거나 맞닿은 구간 합치기 (FR-009 ~ FR-014).
     *
     * @return 날짜 순으로 정렬한 새 응답
     */
    public static Map<LocalDate, Day> normalize(Map<LocalDate, Day> days, Collection<LocalDate> candidates) {
        if (days == null) {
            throw invalid("응답이 비어 있어요.");
        }
        Map<LocalDate, Day> out = new TreeMap<>();
        for (var e : days.entrySet()) {
            if (e.getKey() == null || !candidates.contains(e.getKey())) {
                throw invalid("후보 날짜가 아닌 날짜가 있어요: " + e.getKey());
            }
            Day d = e.getValue();
            if (d == null || d.kind() == null) {
                throw invalid("날짜마다 종일 가능 · 안 됨 · 시간 중 하나를 골라 주세요.");
            }
            if (d.kind() != Kind.RANGES) {
                out.put(e.getKey(), new Day(d.kind(), List.of()));
                continue;
            }
            if (d.ranges().isEmpty() || d.ranges().size() > MAX_INPUT_RANGES) {
                throw invalid("시간을 하나 이상 골라 주세요.");
            }
            for (Range r : d.ranges()) {
                checkRange(r.start(), r.end());
            }
            List<Range> merged = merge(d.ranges());
            if (merged.size() > MAX_RANGES) {
                throw invalid("떨어진 시간은 하루에 " + MAX_RANGES + "개까지 넣을 수 있어요.");
            }
            out.put(e.getKey(), new Day(Kind.RANGES, merged));
        }
        return out;
    }

    /** 30분 단위 · 0 ≤ 시작 < 끝 ≤ 24:00. */
    public static void checkRange(int start, int end) {
        if (start % SLOT_MINUTES != 0 || end % SLOT_MINUTES != 0) {
            throw invalid("시간은 30분 단위(00분 · 30분)로 골라 주세요.");
        }
        if (start < 0 || end > DAY_MINUTES || start >= end) {
            throw invalid("시작은 끝보다 빨라야 하고, 같은 날 24:00 까지만 넣을 수 있어요.");
        }
    }

    /** 겹치거나 맞닿은 구간을 하나로 (FR-010). */
    public static List<Range> merge(List<Range> ranges) {
        List<Range> sorted = new ArrayList<>(ranges);
        sorted.sort(Comparator.comparingInt(Range::start).thenComparingInt(Range::end));
        List<Range> out = new ArrayList<>();
        for (Range r : sorted) {
            if (!out.isEmpty() && r.start() <= out.getLast().end()) {
                Range last = out.removeLast();
                out.add(new Range(last.start(), Math.max(last.end(), r.end())));
            } else {
                out.add(r);
            }
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------ 시각 문자열 (API)

    /** "18:30" → 1110, "24:00" → 1440. */
    public static int parseTime(String hhmm) {
        if (hhmm == null || !hhmm.matches("\\d{2}:\\d{2}")) {
            throw invalid("시각은 HH:mm 형식으로 보내 주세요.");
        }
        int h = Integer.parseInt(hhmm.substring(0, 2));
        int m = Integer.parseInt(hhmm.substring(3));
        if (m >= 60 || h > 24 || (h == 24 && m != 0)) {
            throw invalid("시각이 올바르지 않아요: " + hhmm);
        }
        return h * 60 + m;
    }

    public static String formatTime(int minutes) {
        return String.format("%02d:%02d", minutes / 60, minutes % 60);
    }

    public static LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException | NullPointerException e) {
            throw invalid("날짜는 YYYY-MM-DD 형식으로 보내 주세요.");
        }
    }

    // ------------------------------------------------------------ 저장 형식

    /** {"2026-12-13":{"type":"RANGES","ranges":[[1080,1320]]}, ...} */
    public static String toJson(Map<LocalDate, Day> days) {
        ObjectNode root = JSON.createObjectNode();
        for (var e : new TreeMap<>(days).entrySet()) {
            ObjectNode d = root.putObject(e.getKey().toString());
            d.put("type", e.getValue().kind().name());
            if (e.getValue().kind() == Kind.RANGES) {
                ArrayNode rs = d.putArray("ranges");
                for (Range r : e.getValue().ranges()) {
                    rs.addArray().add(r.start()).add(r.end());
                }
            }
        }
        return JSON.writeValueAsString(root);
    }

    /** null(응답 안 함)이면 null. 저장된 값은 서버가 검증해 넣은 것이라 다시 검증하지 않는다. */
    public static Map<LocalDate, Day> fromJson(String json) {
        if (json == null) {
            return null;
        }
        JsonNode root = JSON.readTree(json);
        Map<LocalDate, Day> out = new TreeMap<>();
        for (var e : root.properties()) {
            Kind kind = Kind.valueOf(e.getValue().get("type").asString());
            List<Range> ranges = new ArrayList<>();
            JsonNode rs = e.getValue().get("ranges");
            if (rs != null) {
                for (JsonNode r : rs) {
                    ranges.add(new Range(r.get(0).asInt(), r.get(1).asInt()));
                }
            }
            out.put(LocalDate.parse(e.getKey()), new Day(kind, ranges));
        }
        return out;
    }

    static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_INPUT, message);
    }
}
