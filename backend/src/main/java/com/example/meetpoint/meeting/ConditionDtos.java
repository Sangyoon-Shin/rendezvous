package com.example.meetpoint.meeting;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** "더 하고 싶은 말" 요청 · 응답 (W-7, specs/005-nl-conditions plan "API"). 원문은 응답에 다시 넣지 않는다. */
public final class ConditionDtos {

    private ConditionDtos() {
    }

    public record PreviewRequest(@NotBlank @Size(max = 200) String text) {
    }

    /** 확인 후 저장할 값 (미리보기의 patch 를 그대로 보낸다). 서버가 다시 검증한다. */
    public record Patch(@Min(10) @Max(180) Integer maxTravelMinutes,
                        @Min(0) @Max(5) Integer maxTransfers, Boolean clearMaxTransfers,
                        @Min(0) @Max(60) Integer maxWalkingMinutes, Boolean clearMaxWalkingMinutes,
                        @Size(max = 16) String preference,
                        @Size(max = 5) List<@NotBlank @Size(max = 16) String> excludeStationIds,
                        @Size(max = 40) String purposeHint) {
    }

    /** 본인 조건 변경 한 줄 (예: 환승 · 상관없음 → 1회까지). */
    public record Change(String field, String label, String before, String after) {
    }

    /** 방장에게 갈 제안 한 줄. kind: EXCLUDE_STATION | PURPOSE */
    public record Suggestion(String kind, String value, String label) {
    }

    /**
     * @param source     AI (해석함) | UNAVAILABLE (AI 를 못 써서 직접 고쳐야 함)
     * @param patch      저장할 때 그대로 보내는 값 (검증을 통과한 값만)
     * @param tools      이 해석에서 불린 Tool (발표 · 확인용)
     */
    public record Preview(String source, List<Change> changes, List<Suggestion> suggestions, List<String> notApplied,
                          Patch patch, List<String> tools) {
    }

    /** 방장에게 보이는 제안 (원문 없음). */
    public record SuggestionView(long id, String nickname, String kind, String value, String label) {
    }

    public record ApplyResult(MeetingDtos.ParticipantView participant, int suggestionsAdded) {
    }
}
