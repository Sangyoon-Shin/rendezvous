package com.example.meetpoint.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.schedule.Availability.Day;
import com.example.meetpoint.schedule.Availability.Kind;
import com.example.meetpoint.schedule.Availability.Range;
import com.example.meetpoint.schedule.ScheduleCalculator.Block;
import com.example.meetpoint.schedule.ScheduleCalculator.Person;
import com.example.meetpoint.schedule.ScheduleCalculator.Result;
import com.example.meetpoint.schedule.ScheduleCalculator.Slot;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** 가능 시간 검증 · 합치기 · 겹침 계산 (specs/003-schedule FR-009 ~ FR-020, SC-002). DB 없이 순수 계산만. */
class ScheduleCalculatorTest {

    private static final LocalDate SAT = LocalDate.of(2026, 12, 19);
    private static final LocalDate SUN = LocalDate.of(2026, 12, 20);
    private static final List<LocalDate> DATES = List.of(SAT, SUN);

    private static int t(String hhmm) {
        return Availability.parseTime(hhmm);
    }

    private static Range r(String a, String b) {
        return new Range(t(a), t(b));
    }

    // ------------------------------------------------------------ 검증 · 합치기

    @Test
    void overlappingAndTouchingRangesAreMerged() {
        var out = Availability.normalize(Map.of(SAT, Day.ranges(r("19:00", "21:00"), r("12:00", "14:00"),
                r("14:00", "15:00"))), DATES);
        assertThat(out.get(SAT).ranges()).containsExactly(r("12:00", "15:00"), r("19:00", "21:00"));
        assertThat(Availability.merge(List.of(r("18:00", "22:00"), r("19:00", "20:00"))))
                .containsExactly(r("18:00", "22:00"));
    }

    @Test
    void invalidAnswersAreRejected() {
        assertThatThrownBy(() -> Availability.normalize(Map.of(LocalDate.of(2026, 12, 25), Day.allDay()), DATES))
                .isInstanceOf(BusinessException.class).hasMessageContaining("후보 날짜");
        assertThatThrownBy(() -> Availability.normalize(Map.of(SAT, Day.ranges(new Range(600, 615))), DATES))
                .hasMessageContaining("30분");
        assertThatThrownBy(() -> Availability.normalize(Map.of(SAT, Day.ranges(r("20:00", "18:00"))), DATES))
                .hasMessageContaining("시작");
        assertThatThrownBy(() -> Availability.normalize(Map.of(SAT, Day.ranges(new Range(1380, 1470))), DATES))
                .hasMessageContaining("24:00");
        // 떨어진 구간 7개는 거부, 맞닿아 하나로 합쳐지는 7개는 받는다 (합친 뒤 6개까지, D-80)
        assertThatThrownBy(() -> Availability.normalize(Map.of(SAT, Day.ranges(r("09:00", "09:30"), r("10:00", "10:30"),
                r("11:00", "11:30"), r("12:00", "12:30"), r("13:00", "13:30"), r("14:00", "14:30"),
                r("15:00", "15:30"))), DATES)).hasMessageContaining("6개");
        assertThat(Availability.normalize(Map.of(SAT, Day.ranges(r("09:00", "09:30"), r("09:30", "10:00"),
                r("10:00", "10:30"), r("10:30", "11:00"), r("11:00", "11:30"), r("11:30", "12:00"),
                r("12:00", "12:30"))), DATES).get(SAT).ranges()).containsExactly(r("09:00", "12:30"));
        assertThatThrownBy(() -> Availability.normalize(Map.of(SAT, new Day(Kind.RANGES, List.of())), DATES))
                .hasMessageContaining("하나 이상");
        assertThatThrownBy(() -> Availability.parseTime("24:30")).isInstanceOf(BusinessException.class);
        assertThat(t("24:00")).isEqualTo(1440);
        assertThat(Availability.formatTime(1110)).isEqualTo("18:30");
    }

    @Test
    void jsonRoundTripKeepsEveryKind() {
        Map<LocalDate, Day> days = Map.of(SAT, Day.ranges(r("12:00", "14:00"), r("18:00", "24:00")), SUN, Day.none(),
                LocalDate.of(2026, 12, 21), Day.allDay());
        String json = Availability.toJson(days);
        assertThat(json).isEqualTo("{\"2026-12-19\":{\"type\":\"RANGES\",\"ranges\":[[720,840],[1080,1440]]},"
                + "\"2026-12-20\":{\"type\":\"NONE\"},\"2026-12-21\":{\"type\":\"ALL_DAY\"}}");
        assertThat(Availability.fromJson(json)).isEqualTo(days);
        assertThat(Availability.fromJson(null)).isNull();
    }

    // ------------------------------------------------------------ 겹침

    @Test
    void slotCountsOnlyWhenTheWholeHalfHourIsInside() {
        // 19:00 ~ 21:00 은 19:00 · 19:30 · 20:00 · 20:30 칸. 18:30 칸은 안 됨 (FR-015)
        Result res = ScheduleCalculator.compute(List.of(SAT), List.of(
                new Person(1, Map.of(SAT, Day.ranges(r("18:00", "22:00")))),
                new Person(2, Map.of(SAT, Day.ranges(r("19:00", "21:00"))))));
        assertThat(res.rangeStart()).isEqualTo(t("18:00"));
        assertThat(res.rangeEnd()).isEqualTo(t("22:00"));
        Slot s1830 = slot(res, SAT, "18:30");
        assertThat(s1830.available()).containsExactly(1L);
        assertThat(s1830.unavailable()).containsExactly(2L);
        assertThat(slot(res, SAT, "20:30").available()).containsExactly(1L, 2L);
        assertThat(res.allAvailable()).containsExactly(new Block(SAT, t("19:00"), t("21:00"), List.of(1L, 2L)));
        assertThat(res.best()).isEmpty();
    }

    @Test
    void allDayDoesNotWidenTheTableButCountsInEverySlot() {
        Result res = ScheduleCalculator.compute(List.of(SAT), List.of(
                new Person(1, Map.of(SAT, Day.allDay())),
                new Person(2, Map.of(SAT, Day.ranges(r("12:00", "14:00"))))));
        assertThat(res.rangeStart()).isEqualTo(t("12:00"));
        assertThat(res.rangeEnd()).isEqualTo(t("14:00"));
        assertThat(res.allAvailable()).containsExactly(new Block(SAT, t("12:00"), t("14:00"), List.of(1L, 2L)));
    }

    @Test
    void noRangeAnswersUseTheDefaultTable() {
        Result res = ScheduleCalculator.compute(DATES, List.of(new Person(1, null), new Person(2, Map.of(SAT, Day.none()))));
        assertThat(res.rangeStart()).isEqualTo(ScheduleCalculator.DEFAULT_START);
        assertThat(res.rangeEnd()).isEqualTo(ScheduleCalculator.DEFAULT_END);
        Slot s = slot(res, SAT, "10:00");
        assertThat(s.noResponse()).containsExactly(1L);
        assertThat(s.unavailable()).containsExactly(2L);
        assertThat(slot(res, SUN, "10:00").noResponse()).containsExactly(1L, 2L);   // 날짜 응답 없음 = 응답 안 함
        assertThat(res.allAvailable()).isEmpty();
        assertThat(res.best()).isEmpty();
    }

    @Test
    void everyoneMeansAllParticipantsNotOnlyThoseWhoAnswered() {
        Result res = ScheduleCalculator.compute(List.of(SAT), List.of(
                new Person(1, Map.of(SAT, Day.ranges(r("18:00", "20:00")))),
                new Person(2, Map.of(SAT, Day.ranges(r("18:00", "20:00")))),
                new Person(3, null)));
        assertThat(res.allAvailable()).isEmpty();
        assertThat(res.best()).containsExactly(new Block(SAT, t("18:00"), t("20:00"), List.of(1L, 2L)));
    }

    @Test
    void bestBlocksAreOrderedByCountThenLengthThenEarliest() {
        Result res = ScheduleCalculator.compute(DATES, List.of(
                new Person(1, Map.of(SAT, Day.ranges(r("10:00", "12:00"), r("18:00", "19:00")),
                        SUN, Day.ranges(r("10:00", "11:00")))),
                new Person(2, Map.of(SAT, Day.ranges(r("18:00", "19:00")), SUN, Day.ranges(r("10:00", "11:00")))),
                new Person(3, Map.of(SAT, Day.none(), SUN, Day.ranges(r("15:00", "17:00"))))));
        assertThat(res.allAvailable()).isEmpty();
        assertThat(res.best()).containsExactly(
                new Block(SAT, t("18:00"), t("19:00"), List.of(1L, 2L)),   // 2명 · 토요일이 먼저
                new Block(SUN, t("10:00"), t("11:00"), List.of(1L, 2L)),
                new Block(SAT, t("10:00"), t("12:00"), List.of(1L)));      // 1명 중 2시간짜리가 먼저
    }

    @Test
    void unavailableForConfirmationListsPeopleWhoCannotCoverTheWholeRange() {
        var people = List.of(new Person(1, Map.of(SAT, Day.allDay())),
                new Person(2, Map.of(SAT, Day.ranges(r("19:00", "21:00")))),
                new Person(3, Map.of(SAT, Day.none())),
                new Person(4, null));
        assertThat(ScheduleCalculator.unavailable(SAT, t("18:00"), t("21:00"), people)).containsExactly(2L, 3L);
        assertThat(ScheduleCalculator.unavailable(SAT, t("19:00"), t("21:00"), people)).containsExactly(3L);
    }

    /** SC-002: 무작위 응답 여러 벌에서 칸별 가능 인원이 응답을 직접 센 값과 같다. */
    @Test
    void slotCountsMatchStoredAnswersForRandomResponses() {
        Random rnd = new Random(7);
        for (int round = 0; round < 200; round++) {
            List<Person> people = new java.util.ArrayList<>();
            for (long id = 1; id <= 1 + rnd.nextInt(8); id++) {
                Map<LocalDate, Day> days = new HashMap<>();
                for (LocalDate d : DATES) {
                    int k = rnd.nextInt(4);
                    if (k == 1) {
                        days.put(d, Day.allDay());
                    } else if (k == 2) {
                        days.put(d, Day.none());
                    } else if (k == 3) {
                        int a = rnd.nextInt(40) * 30;
                        int b = a + (1 + rnd.nextInt(8)) * 30;
                        days.put(d, Day.ranges(new Range(a, Math.min(b, 1440))));
                    }
                }
                people.add(new Person(id, rnd.nextInt(5) == 0 ? null : days));
            }
            Result res = ScheduleCalculator.compute(DATES, people);
            for (var day : res.days()) {
                for (Slot s : day.slots()) {
                    long expected = people.stream().filter(p -> p.days() != null && p.days().get(day.date()) != null
                            && p.days().get(day.date()).covers(s.start(), s.start() + 30)).count();
                    assertThat(s.available()).hasSize((int) expected);
                    assertThat(s.available().size() + s.unavailable().size() + s.noResponse().size())
                            .isEqualTo(people.size());
                }
            }
        }
    }

    private static Slot slot(Result res, LocalDate date, String start) {
        return res.days().stream().filter(d -> d.date().equals(date)).findFirst().orElseThrow().slots().stream()
                .filter(s -> s.start() == t(start)).findFirst().orElseThrow();
    }
}
