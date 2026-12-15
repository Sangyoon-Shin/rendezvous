package com.example.meetpoint.schedule;

import com.example.meetpoint.schedule.Availability.Kind;
import com.example.meetpoint.schedule.ScheduleRepository.Mode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 시간 조율 API 요청 · 응답 (specs/003-schedule contracts/api.md). 날짜는 "YYYY-MM-DD", 시각은 "HH:mm". */
public final class ScheduleDtos {

    private ScheduleDtos() {
    }

    // ------------------------------------------------------------ 요청

    /** 모임 만들기에 붙는 방식 (contracts 1). POLL 은 candidateDates, HOST 는 time. */
    public record ScheduleInput(@NotNull Mode mode, @Size(max = 31) List<String> candidateDates, @Valid TimeInput time) {
    }

    public record TimeInput(@NotNull String date, @NotNull String start, @NotNull String end) {
    }

    /** 방식 · 후보 · 방장 시간 바꾸기 (contracts 3). confirm 이 true 가 아니면 응답이 지워지는 변경은 저장하지 않는다. */
    public record UpdateScheduleRequest(@NotNull Mode mode, @Size(max = 31) List<String> candidateDates,
                                        @Valid TimeInput time, Boolean confirm) {

        public ScheduleInput input() {
            return new ScheduleInput(mode, candidateDates, time);
        }
    }

    /** 가능 시간 응답 (contracts 4). 키는 후보 날짜. */
    public record AvailabilityRequest(@NotNull @Size(max = 31) Map<String, @Valid DayInput> days) {
    }

    public record DayInput(@NotNull Kind type, @Size(max = 10) List<@Valid RangeInput> ranges) {
    }

    public record RangeInput(@NotNull String start, @NotNull String end) {
    }

    /** 시간 확정 (contracts 5). */
    public record ConfirmTimeRequest(@NotNull String date, @NotNull String start, @NotNull String end, Boolean confirm) {
    }

    public enum AttendanceAnswer { YES, NO }

    public record AttendanceRequest(@NotNull AttendanceAnswer answer) {
    }

    // ------------------------------------------------------------ 응답

    public record TimeView(String date, String start, String end, Instant confirmedAt) {
    }

    /** 모임 화면 맨 위 약속 요약 · 추천 버튼 상태 (MeetingView.schedule, contracts 7). */
    public record ScheduleSummary(Mode mode, TimeView confirmedTime) {
    }

    public record PersonView(long id, String nickname, boolean responded) {
    }

    public record RangeView(String start, String end) {
    }

    public record DayView(Kind type, List<RangeView> ranges) {
    }

    public record SlotView(String start, List<Long> available, List<Long> unavailable, List<Long> noResponse) {
    }

    public record GridDay(String date, List<SlotView> slots) {
    }

    public record GridView(String start, String end, int slotMinutes, List<GridDay> days) {
    }

    public record BlockView(String date, String start, String end, int availableCount, List<Long> available) {
    }

    public record Named(long id, String nickname) {
    }

    public record AttendanceView(List<Named> yes, List<Named> no, List<Named> noResponse, AttendanceAnswer mine) {
    }

    /**
     * 일정 보기 (contracts 2). 방식이 없으면 mode 만 null 이고 나머지는 비어 있다.
     *
     * @param editable 지금 가능 시간을 바꿀 수 있는가 (POLL · 미확정 · 지나지 않은 후보 있음)
     */
    public record ScheduleView(Mode mode, List<String> candidateDates, TimeView confirmedTime, boolean editable,
                               List<PersonView> participants, Long myParticipantId, Map<String, DayView> myAvailability,
                               GridView grid, List<BlockView> allAvailable, List<BlockView> best,
                               AttendanceView attendance) {
    }

    /** 확인이 필요해서 저장하지 않은 변경의 내용 (research R7). */
    public record Confirmation(String kind, int droppedResponses, List<String> unavailableNicknames) {
    }

    /** applied 가 false 면 저장하지 않았고 confirmation 을 보여 준 뒤 confirm: true 로 다시 보낸다. */
    public record ApplyResult(boolean applied, ScheduleView schedule, Confirmation confirmation) {

        static ApplyResult applied(ScheduleView v) {
            return new ApplyResult(true, v, null);
        }

        static ApplyResult needConfirm(Confirmation c) {
            return new ApplyResult(false, null, c);
        }
    }
}
