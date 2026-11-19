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
     */
    public record ParticipantView(long id, String nickname, String displayLocation, boolean hasLocation,
                                  String preference, int maxTravelMinutes, Integer maxTransfers,
                                  Integer maxWalkingMinutes, boolean me) {
    }

    /**
     * @param host                     요청한 사람이 주최자 토큰을 가졌는지
     * @param locationsDeleteAt        원본 좌표가 지워지는 시각 (명세서 15.2)
     * @param latestRecommendationId   가장 최근 추천 작업 (없으면 null)
     */
    public record MeetingView(String title, String subpurposeCode, String purposeLabel, Instant createdAt,
                              Instant locationsDeleteAt, List<ParticipantView> participants, String latestRecommendationId,
                              boolean host, Long myParticipantId) {
    }

    /** 모임 생성 응답: 토큰은 이때 한 번만 준다 (DB 에는 해시만). */
    public record CreateMeetingResponse(String shareToken, String hostToken, MeetingView meeting) {
    }

    public record JoinResponse(String participantToken, ParticipantView participant) {
    }
}
