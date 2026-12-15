package com.example.meetpoint.schedule;

import com.example.meetpoint.schedule.ScheduleDtos.ScheduleInput;
import com.example.meetpoint.schedule.ScheduleDtos.TimeInput;
import com.example.meetpoint.schedule.ScheduleRepository.Mode;
import com.example.meetpoint.schedule.ScheduleRepository.State;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/** 후보 날짜 · 방장 시간 검증 (specs/003-schedule FR-005 · FR-006 · FR-008). 모임 만들기와 일정 바꾸기가 같이 쓴다. */
public final class ScheduleRules {

    /** 모든 날짜 · 시각은 한국 시간 (FR-008) */
    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 후보 날짜 최대 개수 [가설] (FR-005) */
    public static final int MAX_CANDIDATES = 14;
    /** 오늘부터 고를 수 있는 날 수 [가설] (FR-005) */
    public static final int MAX_DAYS_AHEAD = 60;

    private ScheduleRules() {
    }

    public record Time(LocalDate date, int start, int end) {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(SEOUL));
    }

    /** 모임 만들 때의 첫 상태. HOST 는 저장과 함께 확정이다 (FR-006). */
    public static State initial(ScheduleInput in, LocalDate today, Instant now) {
        if (in.mode() == Mode.POLL) {
            return new State(Mode.POLL, candidates(in.candidateDates(), today, List.of()), null, null, null, null);
        }
        Time t = time(in.time(), today, null);
        return new State(Mode.HOST, List.of(), t.date(), t.start(), t.end(), now);
    }

    /**
     * 후보 날짜: 1 ~ 14개, 중복 없음, 새로 더하는 날짜는 오늘 ~ 60일 안. 이미 있던 날짜(kept)는 지났어도 둘 수 있다.
     *
     * @return 오름차순
     */
    public static List<LocalDate> candidates(List<String> raw, LocalDate today, Collection<LocalDate> kept) {
        if (raw == null || raw.isEmpty()) {
            throw Availability.invalid("후보 날짜를 하나 이상 골라 주세요.");
        }
        TreeSet<LocalDate> dates = new TreeSet<>();
        for (String s : raw) {
            LocalDate d = Availability.parseDate(s);
            if (!dates.add(d)) {
                throw Availability.invalid("같은 날짜가 두 번 들어 있어요.");
            }
            if (!kept.contains(d)) {
                checkDate(d, today);
            }
        }
        if (dates.size() > MAX_CANDIDATES) {
            throw Availability.invalid("후보 날짜는 " + MAX_CANDIDATES + "개까지 고를 수 있어요.");
        }
        return List.copyOf(dates);
    }

    /** 방장 시간 · 확정 시간: 날짜는 오늘 ~ 60일(같은 날짜로 다시 저장하면 지났어도 둠), 30분 단위, 같은 날 안. */
    public static Time time(TimeInput in, LocalDate today, LocalDate keptDate) {
        if (in == null) {
            throw Availability.invalid("날짜와 시작 · 끝 시각을 넣어 주세요.");
        }
        LocalDate d = Availability.parseDate(in.date());
        if (!d.equals(keptDate)) {
            checkDate(d, today);
        }
        int start = Availability.parseTime(in.start());
        int end = Availability.parseTime(in.end());
        Availability.checkRange(start, end);
        return new Time(d, start, end);
    }

    private static void checkDate(LocalDate d, LocalDate today) {
        if (d.isBefore(today)) {
            throw Availability.invalid("지난 날짜는 고를 수 없어요.");
        }
        if (d.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw Availability.invalid("오늘부터 " + MAX_DAYS_AHEAD + "일 안의 날짜만 고를 수 있어요.");
        }
    }
}
