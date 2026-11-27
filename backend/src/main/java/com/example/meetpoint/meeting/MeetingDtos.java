package com.example.meetpoint.meeting;

import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Origin;
import com.example.meetpoint.transit.preference.TransitPreference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** 모임·참여자 API 의 요청·응답 (명세서 18.1). 어떤 응답에도 원본 좌표·토큰 해시를 넣지 않는다. */
public final class MeetingDtos {

    private MeetingDtos() {
    }

    public record CreateMeetingRequest(@NotNull Subpurpose subpurposeCode, @Size(max = 40) String title) {
    }

    public record UpdateMeetingRequest(Subpurpose subpurposeCode, @Size(max = 40) String title) {
    }

    /**
     * 참여 등록 (명세서 3.2 간편 모드: 출발지·최대 이동시간 필수, 선호는 선택).
     * 출발지는 origin(검색 결과 좌표) 또는 originStationId 중 하나.
     */
    public record JoinRequest(
            @NotBlank @Size(max = 20) String nickname,
            @Valid Origin origin,
            @Size(max = 16) String originStationId,
            @Min(10) @Max(180) Integer maxTravelMinutes,
            @Min(0) @Max(5) Integer maxTransfers,
            @Min(0) @Max(60) Integer maxWalkingMinutes,
            TransitPreference preference) {
    }

    /** 본인 정보 수정. 보낸 값만 바뀐다. 환승·도보 제한을 없애려면 clear* = true. */
    public record UpdateParticipantRequest(
            @Size(min = 1, max = 20) String nickname,
            @Valid Origin origin,
            @Size(max = 16) String originStationId,
            @Min(10) @Max(180) Integer maxTravelMinutes,
            @Min(0) @Max(5) Integer maxTransfers,
            Boolean clearMaxTransfers,
            @Min(0) @Max(60) Integer maxWalkingMinutes,
            Boolean clearMaxWalkingMinutes,
            TransitPreference preference) {
    }

    /**
     * 참여자 공유용 표시 (15.2). 좌표 없음.
     *
     * @param hasLocation 출발지가 아직 있는지 (14일이 지나면 삭제돼 false)
     * @param me          요청한 참여자 본인인지
     * @param addedByHost 주최자가 직접 추가했는지 (주최자가 고치고 뺀다, 투표는 못 함 — D-56)
     */
    public record ParticipantView(long id, String nickname, String displayLocation, boolean hasLocation,
                                  String preference, int maxTravelMinutes, Integer maxTransfers,
                                  Integer maxWalkingMinutes, boolean me, boolean addedByHost) {
    }

    /**
     * @param host                     요청한 사람이 주최자 토큰을 가졌는지
     * @param locationsDeleteAt        원본 좌표가 지워지는 시각 (명세서 15.2)
     * @param latestRecommendationId   가장 최근 추천 작업 (없으면 null)
     * @param decision                 가장 최근 추천에 대한 투표와 주최자 확정 (D-54)
     */
    public record MeetingView(String title, String subpurposeCode, String purposeLabel, Instant createdAt,
                              Instant locationsDeleteAt, List<ParticipantView> participants, String latestRecommendationId,
                              boolean host, Long myParticipantId, Decision decision) {
    }

    /** 추천 실행 옵션 (본문 없이 보내도 된다). excludeStationIds: 후보에서 뺄 역 묶음 id (D-57) */
    public record RecommendRequest(@Size(max = 30) List<@NotBlank @Size(max = 16) String> excludeStationIds) {
    }

    // ------------------------------------------------------------ 투표·확정 (D-54)

    /** 참여자 투표 또는 주최자 확정. 대상은 가장 최근 추천의 결과 카드에 나온 후보만. */
    public record PickRequest(@NotBlank @Size(max = 32) String recommendationId,
                              @NotBlank @Size(max = 16) String stationGroupId) {
    }

    /**
     * @param recommendationId 표가 묶인 추천 (가장 최근 추천, 없으면 null)
     * @param tallies          후보별 표 (표가 있는 후보만, 많은 순)
     * @param myVote           요청한 참여자의 표 (없으면 null)
     * @param confirmed        주최자가 확정한 곳 (없으면 null)
     */
    public record Decision(String recommendationId, List<Tally> tallies, String myVote, ConfirmedView confirmed) {
    }

    /** @param voters 투표한 참여자 이름 (모임 안에서는 이름이 이미 공유되므로 보여 줌) */
    public record Tally(String stationGroupId, int count, List<String> voters) {
    }

    /**
     * @param stationName               확정 시점의 역 이름
     * @param fromLatestRecommendation  가장 최근 추천의 후보인지 (다시 추천받은 뒤면 false — 화면에서 "이전 추천에서 확정" 표시)
     */
    public record ConfirmedView(String stationGroupId, String stationName, Instant confirmedAt,
                                boolean fromLatestRecommendation) {
    }

    /** 모임 생성 응답: 토큰은 이때 한 번만 준다 (DB 에는 해시만). */
    public record CreateMeetingResponse(String shareToken, String hostToken, MeetingView meeting) {
    }

    public record JoinResponse(String participantToken, ParticipantView participant) {
    }
}
