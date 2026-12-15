package com.example.meetpoint.schedule;

import com.example.meetpoint.schedule.Availability.Day;
import com.example.meetpoint.schedule.Availability.Kind;
import com.example.meetpoint.schedule.Availability.Range;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 가능 시간 겹침 계산 (specs/003-schedule research R5, FR-015 ~ FR-020). DB · 웹 없이 순수 계산만 해서
 * 화면 숫자와 저장된 응답이 같은지(SC-002)를 단위 테스트로 확인하고, W-7.2 Tool 도 같은 계산을 쓴다.
 */
public final class ScheduleCalculator {

    /** 구간 응답이 하나도 없을 때의 표 범위 10:00 ~ 22:00 [가설] (FR-017) */
    public static final int DEFAULT_START = 10 * 60;
    public static final int DEFAULT_END = 22 * 60;
    /** 전원 가능한 칸이 없을 때 보여 줄 묶음 수 (FR-020) */
    public static final int BEST_LIMIT = 3;

    private ScheduleCalculator() {
    }

    /** @param days 날짜별 응답. null 이면 아직 응답 안 함 */
    public record Person(long id, Map<LocalDate, Day> days) {
    }

    public record Slot(int start, List<Long> available, List<Long> unavailable, List<Long> noResponse) {
    }

    public record DayGrid(LocalDate date, List<Slot> slots) {
    }

    /** 같은 날짜의 연속된 칸 묶음 [start, end). */
    public record Block(LocalDate date, int start, int end, List<Long> available) {

        public int count() {
            return available.size();
        }
    }

    public record Result(int rangeStart, int rangeEnd, List<DayGrid> days, List<Block> allAvailable, List<Block> best) {
    }

    private enum State { YES, NO, UNKNOWN }

    public static Result compute(List<LocalDate> dates, List<Person> people) {
        int[] range = range(dates, people);
        List<DayGrid> grid = new ArrayList<>();
        List<Block> all = new ArrayList<>();
        List<Block> candidates = new ArrayList<>();
        for (LocalDate date : dates) {
            List<Slot> slots = new ArrayList<>();
            for (int t = range[0]; t < range[1]; t += Availability.SLOT_MINUTES) {
                List<Long> yes = new ArrayList<>();
                List<Long> no = new ArrayList<>();
                List<Long> unknown = new ArrayList<>();
                for (Person p : people) {
                    switch (state(p, date, t, t + Availability.SLOT_MINUTES)) {
                        case YES -> yes.add(p.id());
                        case NO -> no.add(p.id());
                        case UNKNOWN -> unknown.add(p.id());
                    }
                }
                slots.add(new Slot(t, List.copyOf(yes), List.copyOf(no), List.copyOf(unknown)));
            }
            grid.add(new DayGrid(date, List.copyOf(slots)));
            List<Block> blocks = blocks(date, slots);
            for (Block b : blocks) {
                if (!people.isEmpty() && b.count() == people.size()) {
                    all.add(b);   // 참여자 전원 (응답한 사람 전원이 아님, FR-019)
                }
            }
            candidates.addAll(blocks);
        }
        List<Block> best = !all.isEmpty() ? List.of() : candidates.stream()
                .sorted(Comparator.comparingInt(Block::count).reversed()
                        .thenComparing(Comparator.comparingInt((Block b) -> b.end() - b.start()).reversed())
                        .thenComparing(Block::date).thenComparingInt(Block::start))
                .limit(BEST_LIMIT).toList();
        return new Result(range[0], range[1], List.copyOf(grid), List.copyOf(all), best);
    }

    /**
     * [start, end) 에 안 되는 참여자 (확정 전 확인, FR-023). 그 날짜에 "안 됨"이거나 구간이 이 범위를 다 덮지 못하면 안 됨.
     * 응답하지 않은 사람은 넣지 않는다.
     */
    public static List<Long> unavailable(LocalDate date, int start, int end, List<Person> people) {
        return people.stream().filter(p -> state(p, date, start, end) == State.NO).map(Person::id).toList();
    }

    /** 표 범위: 구간 응답의 가장 이른 시작 ~ 가장 늦은 끝. "종일 가능"은 범위를 넓히지 않는다 (FR-017). */
    static int[] range(List<LocalDate> dates, List<Person> people) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (Person p : people) {
            if (p.days() == null) {
                continue;
            }
            for (LocalDate date : dates) {
                Day d = p.days().get(date);
                if (d == null || d.kind() != Kind.RANGES) {
                    continue;
                }
                for (Range r : d.ranges()) {
                    min = Math.min(min, r.start());
                    max = Math.max(max, r.end());
                }
            }
        }
        return min == Integer.MAX_VALUE ? new int[] {DEFAULT_START, DEFAULT_END} : new int[] {min, max};
    }

    private static State state(Person p, LocalDate date, int from, int to) {
        Day d = p.days() == null ? null : p.days().get(date);
        if (d == null) {
            return State.UNKNOWN;
        }
        return d.covers(from, to) ? State.YES : State.NO;
    }

    /** 같은 가능한 사람들이 이어지는 칸끼리 묶는다 (가능한 사람이 없는 칸은 버림). */
    private static List<Block> blocks(LocalDate date, List<Slot> slots) {
        List<Block> out = new ArrayList<>();
        Block open = null;
        for (Slot s : slots) {
            if (open != null && open.available().equals(s.available()) && open.end() == s.start()) {
                open = new Block(date, open.start(), s.start() + Availability.SLOT_MINUTES, open.available());
                continue;
            }
            if (open != null) {
                out.add(open);
            }
            open = s.available().isEmpty() ? null
                    : new Block(date, s.start(), s.start() + Availability.SLOT_MINUTES, s.available());
        }
        if (open != null) {
            out.add(open);
        }
        return out;
    }
}
