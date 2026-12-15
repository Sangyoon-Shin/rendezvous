package com.example.meetpoint.meeting;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.ai.ConditionTools;
import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.meeting.ConditionDtos.Preview;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.meeting.ConditionDtos.DayPatch;
import com.example.meetpoint.meeting.ConditionDtos.RangePatch;
import com.example.meetpoint.schedule.Availability.Day;
import com.example.meetpoint.schedule.Availability.Range;
import com.example.meetpoint.schedule.ScheduleRepository.Mode;
import com.example.meetpoint.schedule.ScheduleRepository.State;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** "더 하고 싶은 말" 검증 · 역 검색 (W-7, specs/005-nl-conditions plan R2 · R3, 005-nl-conditions-2 R3 · R4). AI 없이 순수 계산만. */
class ConditionServiceTest {

    private static StationArea area(String id, String name) {
        return new StationArea(id, name, List.of("2호선"), 37.5, 127.0, "주소", Map.of());
    }

    private static final StationData DATA = new StationData(null, Map.of(
            "G1", area("G1", "강남"), "G2", area("G2", "잠실(송파구청)"), "G3", area("G3", "잠실나루"),
            "G4", area("G4", "잠실새내"), "G5", area("G5", "홍대입구")), "서울", "2026-09", "v1");

    /** 지금 조건: 최대 45분, 환승 · 도보 상관없음, 최적. */
    private static final MeetingRepository.Participant ME = new MeetingRepository.Participant(1, 10, "지영", "홍대입구역 근처",
            "OPTIMAL", 45, null, null, 1, true);

    private final ConditionService service = new ConditionService(null, null, null, null, null, new CustomPurposeDictionary(),
            null, null, null);

    private Preview check(Integer travel, Integer transfers, Integer walking, String pref, List<String> exclude,
                          String purpose) {
        return service.checked(ME, DATA, travel, transfers, null, walking, null, pref, exclude, purpose, List.of(), List.of());
    }

    @Test
    void validValuesBecomeChangesAndSuggestions() {
        Preview p = check(90, 1, 10, "SUBWAY_FIRST", List.of("G1"), "DINING_MEAL");
        assertThat(p.changes()).extracting(ConditionDtos.Change::field)
                .containsExactly("maxTravelMinutes", "maxTransfers", "maxWalkingMinutes", "preference");
        assertThat(p.changes().get(1).after()).isEqualTo("1회까지");
        assertThat(p.suggestions()).extracting(ConditionDtos.Suggestion::label).containsExactly("강남", "식사");
        assertThat(p.notApplied()).isEmpty();
        assertThat(p.patch().maxTravelMinutes()).isEqualTo(90);
    }

    @Test
    void outOfRangeUnknownStationAndPurposeGoToNotApplied() {
        Preview p = check(500, 9, 99, "ROCKET", List.of("NOPE"), "HACK");
        assertThat(p.changes()).isEmpty();
        assertThat(p.suggestions()).isEmpty();
        assertThat(p.notApplied()).hasSize(6);
        assertThat(p.patch().maxTravelMinutes()).isNull();
        assertThat(p.patch().excludeStationIds()).isEmpty();
    }

    @Test
    void sameAsNowIsNotAChange() {
        assertThat(check(45, null, null, "OPTIMAL", List.of(), null).changes()).isEmpty();
    }

    @Test
    void clearOnlyWhenSomethingIsSet() {
        Preview noop = service.checked(ME, DATA, null, null, true, null, true, null, List.of(), null, List.of(), List.of());
        assertThat(noop.changes()).isEmpty();
        var limited = new MeetingRepository.Participant(1, 10, "지영", "근처", "OPTIMAL", 45, 1, 10, 1, true);
        Preview cleared = service.checked(limited, DATA, null, null, true, null, true, null, List.of(), null, List.of(), List.of());
        assertThat(cleared.changes()).extracting(ConditionDtos.Change::after).containsExactly("상관없음", "상관없음");
        assertThat(cleared.patch().clearMaxTransfers()).isTrue();
    }

    @Test
    void valueWinsOverClearWhenBothArrive() {
        Preview p = service.checked(ME, DATA, 45, 1, true, null, true, "OPTIMAL", List.of(), null, List.of(), List.of());
        assertThat(p.changes()).extracting(ConditionDtos.Change::after).containsExactly("1회까지");
        assertThat(p.patch().clearMaxTransfers()).isNull();
        var t = service.checkTime(new ConditionService.TimeState(LocalDate.of(2026, 12, 15), State.NONE, Map.of(), 1320),
                null, "23:00", true);
        assertThat(t.homeBy()).isEqualTo(1380);
        assertThat(t.clearHomeBy()).isFalse();
    }

    @Test
    void aiNotesAreTrimmedAndLimited() {
        Preview p = service.checked(ME, DATA, null, null, null, null, null, null, List.of(), null,
                List.of("가".repeat(100), "b", "c", "d", "e", "f"), List.of());
        assertThat(p.notApplied()).hasSize(5);
        assertThat(p.notApplied().getFirst()).hasSize(61);
    }

    @Test
    void stationSearchPrefersExactName() {
        assertThat(ConditionTools.search(DATA, "잠실")).extracting(ConditionTools.StationMatch::id).containsExactly("G2");
        assertThat(ConditionTools.search(DATA, "강남역")).extracting(ConditionTools.StationMatch::id).containsExactly("G1");
        assertThat(ConditionTools.search(DATA, "잠실새")).extracting(ConditionTools.StationMatch::id).containsExactly("G4");
        assertThat(ConditionTools.search(DATA, "판타지")).isEmpty();
        assertThat(ConditionTools.search(DATA, "강남 쪽")).extracting(ConditionTools.StationMatch::id).containsExactly("G1");
        assertThat(ConditionTools.search(DATA, "홍대입구역 근처")).extracting(ConditionTools.StationMatch::id).containsExactly("G5");
    }

    @Test
    void textIsCleanedAndCut() {
        assertThat(ConditionService.clean(" a\u0000b\n ")).isEqualTo("a b");
        assertThat(ConditionService.clean("가".repeat(300))).hasSize(ConditionService.MAX_TEXT);
    }

    @Test
    void purposeHintAcceptsThemeCodesAndLabels() {
        var dict = new CustomPurposeDictionary();
        var theme = dict.themes().getFirst();
        assertThat(service.resolvePurpose("DINING_MEAL")).isEqualTo(Subpurpose.DINING_MEAL);
        assertThat(service.resolvePurpose(theme.code())).isEqualTo(theme.base());
        assertThat(service.resolvePurpose("식사")).isEqualTo(Subpurpose.DINING_MEAL);
        assertThat(service.resolvePurpose("HACK")).isNull();
    }

    // ------------------------------------------------------------ 가능 시간 · 귀가 마감 (W-7.2)

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);   // 화
    private static final LocalDate SAT = LocalDate.of(2026, 12, 19);
    private static final LocalDate SUN = LocalDate.of(2026, 12, 20);
    private static final LocalDate PAST = LocalDate.of(2026, 12, 14);
    private static final State POLL = new State(Mode.POLL, List.of(PAST, SAT, SUN), null, null, null, null);

    private static ConditionService.TimeState time(State s, Map<LocalDate, Day> mine, Integer homeBy) {
        return new ConditionService.TimeState(TODAY, s, mine, homeBy);
    }

    private static DayPatch ranges(LocalDate d, String... hhmm) {
        List<RangePatch> rs = new java.util.ArrayList<>();
        for (int i = 0; i < hhmm.length; i += 2) {
            rs.add(new RangePatch(hhmm[i], hhmm[i + 1]));
        }
        return new DayPatch(d.toString(), "RANGES", rs);
    }

    @Test
    void availabilityOnCandidateDatesBecomesChangesRoundedInward() {
        var c = service.checkTime(time(POLL, Map.of(SUN, Day.allDay()), null),
                List.of(ranges(SAT, "18:15", "21:45"), new DayPatch(SUN.toString(), "NONE", null)), null, null);
        assertThat(c.notApplied()).isEmpty();
        assertThat(c.days()).containsEntry(SAT, Day.ranges(new Range(1110, 1290))).containsEntry(SUN, Day.none());
        assertThat(c.changes()).extracting(ConditionDtos.Change::label).containsExactly("가능 시간 12/19(토)", "가능 시간 12/20(일)");
        assertThat(c.changes().get(0).before()).isEqualTo("응답 없음");
        assertThat(c.changes().get(0).after()).isEqualTo("18:30~21:30");
        assertThat(c.changes().get(1).before()).isEqualTo("종일 가능");
    }

    @Test
    void nonCandidatePastSameAndBadRangesAreNotApplied() {
        var c = service.checkTime(time(POLL, Map.of(SAT, Day.allDay()), null), List.of(
                new DayPatch("2026-12-22", "ALL_DAY", null), new DayPatch(PAST.toString(), "ALL_DAY", null),
                new DayPatch(SAT.toString(), "ALL_DAY", null), ranges(SUN, "21:00", "20:00"),
                new DayPatch("내일", "ALL_DAY", null)), null, null);
        assertThat(c.days()).isEmpty();
        assertThat(c.changes()).isEmpty();
        assertThat(c.notApplied()).hasSize(4).anyMatch(n -> n.contains("12/22(화)")).anyMatch(n -> n.contains("넣을 수 없는 시간"));
    }

    @Test
    void touchingRangesMergeAndTooManyAreRejected() {
        var merged = service.checkTime(time(POLL, Map.of(), null), List.of(ranges(SAT, "12:00", "14:00", "14:00", "16:00")), null, null);
        assertThat(merged.days().get(SAT)).isEqualTo(Day.ranges(new Range(720, 960)));
        var many = service.checkTime(time(POLL, Map.of(), null), List.of(ranges(SAT, "01:00", "02:00", "03:00", "04:00",
                "05:00", "06:00", "07:00", "08:00", "09:00", "10:00", "11:00", "12:00", "13:00", "14:00")), null, null);
        assertThat(many.days()).isEmpty();
        assertThat(many.notApplied()).singleElement().asString().contains("6개");
    }

    @Test
    void availabilityIsRefusedWhenMeetingDoesNotTakeIt() {
        var host = new State(Mode.HOST, List.of(), SAT, 1080, 1260, Instant.EPOCH);
        var confirmed = new State(Mode.POLL, List.of(SAT), SAT, 1080, 1260, Instant.EPOCH);
        var allPast = new State(Mode.POLL, List.of(PAST), null, null, null, null);
        for (State s : List.of(host, confirmed, allPast, State.NONE)) {
            var c = service.checkTime(time(s, Map.of(), null), List.of(new DayPatch(SAT.toString(), "ALL_DAY", null)), null, null);
            assertThat(c.days()).isEmpty();
            assertThat(c.notApplied()).hasSize(1);
        }
    }

    @Test
    void homeByIsFlooredToHalfHourAndCanBeCleared() {
        var set = service.checkTime(time(State.NONE, Map.of(), null), null, "22:45", null);
        assertThat(set.homeBy()).isEqualTo(1350);
        assertThat(set.changes()).singleElement().satisfies(ch -> {
            assertThat(ch.before()).isEqualTo("없음");
            assertThat(ch.after()).isEqualTo("22:30");
        });
        assertThat(service.checkTime(time(State.NONE, Map.of(), 1320), null, "22:00", null).changes()).isEmpty();
        assertThat(service.checkTime(time(State.NONE, Map.of(), null), null, "24:00", null).notApplied()).hasSize(1);
        assertThat(service.checkTime(time(State.NONE, Map.of(), null), null, "밤 10시", null).notApplied()).hasSize(1);
        assertThat(service.checkTime(time(State.NONE, Map.of(), null), null, null, true).changes()).isEmpty();
        var cleared = service.checkTime(time(State.NONE, Map.of(), 1320), null, null, true);
        assertThat(cleared.clearHomeBy()).isTrue();
        assertThat(cleared.changes().getFirst().after()).isEqualTo("없음");
    }
}
