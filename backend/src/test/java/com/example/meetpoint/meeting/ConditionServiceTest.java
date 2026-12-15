package com.example.meetpoint.meeting;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.ai.ConditionTools;
import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.meeting.ConditionDtos.Preview;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.Subpurpose;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** "더 하고 싶은 말" 검증 · 역 검색 (W-7, specs/005-nl-conditions plan R2 · R3). AI 없이 순수 계산만. */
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

    private final ConditionService service = new ConditionService(null, null, null, null, null, new CustomPurposeDictionary());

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
}
