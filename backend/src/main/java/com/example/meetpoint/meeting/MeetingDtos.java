package com.example.meetpoint.meeting;

import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.CustomPurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Origin;
import com.example.meetpoint.schedule.ScheduleDtos.ScheduleInput;
import com.example.meetpoint.schedule.ScheduleDtos.ScheduleSummary;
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

    /**
     * @param customPurpose 직접 입력 목적의 해석 결과 (D-40, POST /api/prototype/purposes/interpret). 원문은 받지 않는다.
     *                      subpurposeCode 에는 해석된 목적을 넣어 보낸다
     */
    public record CreateMeetingRequest(@NotNull Subpurpose subpurposeCode, @Size(max = 40) String title,
                                       @Valid CustomPurpose customPurpose, @Valid ScheduleInput schedule) {

        public CreateMeetingRequest(Subpurpose subpurposeCode, String title) {
            this(subpurposeCode, title, null);
        }

        public CreateMeetingRequest(Subpurpose subpurposeCode, String title, CustomPurpose customPurpose) {
            this(subpurposeCode, title, customPurpose, null);
        }
    }

    /** 목적(subpurposeCode)을 바꾸면 직접 입력 해석은 customPurpose 로 새로 받고, 비우면 지운다. */
    public record UpdateMeetingRequest(Subpurpose subpurposeCode, @Size(max = 40) String title,
                                       @Valid CustomPurpose customPurpose) {

        public UpdateMeetingRequest(Subpurpose subpurposeCode, String title) {
            this(subpurposeCode, title, null);
        }
    }

    /**
     * 모임의 직접 입력 목적 (D-40). 원문은 없다.
     *
     * @param themeLabel 업종 테마 이름 (없으면 null)
     * @param message    화면 안내 문장
     */
    public record CustomPurposeView(String themeCode, String themeLabel, String keyword, String source,
                                    String message) {
    }

    /**
     * 참여 등록 (명세서 3.2 간편 모드: 출발지·최대 이동시간 필수, 선호는 선택).
     * 출발지는 origin(검색 결과 좌표) 또는 originStationId 중 하나.
     *
     * @param shareRoute 내 이동 경로를 다른 참여자에게 보여 줄지 (D-35, 비우면 비공개)
     */
    public record JoinRequest(
            @NotBlank @Size(max = 20) String nickname,
            @Valid Origin origin,
            @Size(max = 16) String originStationId,
            @Min(10) @Max(180) Integer maxTravelMinutes,
            @Min(0) @Max(5) Integer maxTransfers,
            @Min(0) @Max(60) Integer maxWalkingMinutes,
            TransitPreference preference,
            Boolean shareRoute) {

        /** 경로 공개 동의 없는 형식 (비공개). */
        public JoinRequest(String nickname, Origin origin, String originStationId, Integer maxTravelMinutes,
                           Integer maxTransfers, Integer maxWalkingMinutes, TransitPreference preference) {
            this(nickname, origin, originStationId, maxTravelMinutes, maxTransfers, maxWalkingMinutes, preference, null);
        }
    }

    /**
     * 본인 정보 수정. 보낸 값만 바뀐다. 환승·도보 제한을 없애려면 clear* = true.
     * shareRoute 만 바꾸면 추천 입력이 아니므로 기존 결과가 stale 이 되지 않는다 (D-35).
     */
    public record UpdateParticipantRequest(
            @Size(min = 1, max = 20) String nickname,
            @Valid Origin origin,
            @Size(max = 16) String originStationId,
            @Min(10) @Max(180) Integer maxTravelMinutes,
            @Min(0) @Max(5) Integer maxTransfers,
            Boolean clearMaxTransfers,
            @Min(0) @Max(60) Integer maxWalkingMinutes,
            Boolean clearMaxWalkingMinutes,
            TransitPreference preference,
            Boolean shareRoute) {

        /** 경로 공개 설정을 바꾸지 않는 형식. */
        public UpdateParticipantRequest(String nickname, Origin origin, String originStationId, Integer maxTravelMinutes,
                                        Integer maxTransfers, Boolean clearMaxTransfers, Integer maxWalkingMinutes,
                                        Boolean clearMaxWalkingMinutes, TransitPreference preference) {
            this(nickname, origin, originStationId, maxTravelMinutes, maxTransfers, clearMaxTransfers,
                    maxWalkingMinutes, clearMaxWalkingMinutes, preference, null);
        }

        boolean changesRecommendationInput() {
            return nickname != null || origin != null || (originStationId != null && !originStationId.isBlank())
                    || maxTravelMinutes != null || maxTransfers != null || Boolean.TRUE.equals(clearMaxTransfers)
                    || maxWalkingMinutes != null || Boolean.TRUE.equals(clearMaxWalkingMinutes) || preference != null;
        }
    }

    /**
     * 참여자 공유용 표시 (15.2). 좌표 없음.
     *
     * @param hasLocation 출발지가 아직 있는지 (14일이 지나면 삭제돼 false)
     * @param me          요청한 참여자 본인인지
     * @param shareRoute  이동 경로를 다른 참여자에게 공개하는지 (D-35)
     * @param addedByHost 주최자가 직접 추가했는지 (주최자가 고치고 뺀다, 투표는 못 함 — D-56)
     */
    public record ParticipantView(long id, String nickname, String displayLocation, boolean hasLocation,
                                  String preference, int maxTravelMinutes, Integer maxTransfers,
                                  Integer maxWalkingMinutes, boolean me, boolean shareRoute, boolean addedByHost) {
    }

    /**
     * @param host                     요청한 사람이 주최자 토큰을 가졌는지
     * @param locationsDeleteAt        원본 좌표가 지워지는 시각 (명세서 15.2)
     * @param latestRecommendationId   가장 최근 추천 작업 (없으면 null)
     * @param decision                 가장 최근 추천에 대한 투표와 주최자 확정 (D-54)
     * @param hostIsMember             방장이 회원인 모임인지 (001-member: 방장 기능은 그 회원으로 로그인해야 씀)
     * @param memberParticipant        요청한 참여자가 로그인 회원에 연결된 참여자인지 (001-member)
     * @param suggestions              참여자들의 모임 전체 요청 (제외 역 · 목적). 방장에게만 채운다 (W-7)
     * @param schedule                 시간 정하는 방식 · 확정된 약속 시간 (W-5, 방식 없는 모임은 mode null)
     */
    public record MeetingView(String title, String subpurposeCode, String purposeLabel, Instant createdAt,
                              Instant locationsDeleteAt, List<ParticipantView> participants, String latestRecommendationId,
                              boolean host, Long myParticipantId, CustomPurposeView customPurpose,
                              Decision decision, boolean hostIsMember, boolean memberParticipant,
                              List<ConditionDtos.SuggestionView> suggestions, ScheduleSummary schedule) {

        public MeetingView(String title, String subpurposeCode, String purposeLabel, Instant createdAt,
                           Instant locationsDeleteAt, List<ParticipantView> participants, String latestRecommendationId,
                           boolean host, Long myParticipantId, CustomPurposeView customPurpose, Decision decision) {
            this(title, subpurposeCode, purposeLabel, createdAt, locationsDeleteAt, participants, latestRecommendationId,
                    host, myParticipantId, customPurpose, decision, false, false, List.of(), null);
        }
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
     * @param arrivalPoint              지도에 찍을 좌표 (역 데이터에 없으면 null)
     * @param changedSince              확정한 추천 뒤 참여자가 바뀐 것 (없으면 null)
     */
    public record ConfirmedView(String stationGroupId, String stationName, Instant confirmedAt,
                                boolean fromLatestRecommendation,
                                com.example.meetpoint.recommendation.dto.RecommendationResult.ArrivalPoint arrivalPoint,
                                ChangedSince changedSince) {
    }

    /**
     * 장소를 확정한 추천을 돌린 뒤 참여자가 바뀐 것. 화면이 "다시 추천받아 보세요"를 띄운다.
     * 이름만 준다 (출발지 · 조건 내용은 주지 않는다). 귀가 마감은 추천 입력이 아니라 세지 않는다.
     *
     * @param joined  그 뒤 들어온 사람 이름
     * @param changed 출발지 · 조건 · 이름을 바꾼 사람 (지금 이름)
     * @param left    그 뒤 나간 사람 수
     */
    public record ChangedSince(List<String> joined, List<String> changed, int left) {
    }

    /** 모임 생성 응답: 토큰은 이때 한 번만 준다 (DB 에는 해시만). */
    public record CreateMeetingResponse(String shareToken, String hostToken, MeetingView meeting) {
    }

    public record JoinResponse(String participantToken, ParticipantView participant) {
    }

    /** 이 브라우저의 비회원 참여를 회원에 연결 (001-member). 참여자 토큰으로 본인임을 보인다. */
    public record ClaimRequest(@NotBlank @Size(max = 100) String shareToken,
                               @NotBlank @Size(max = 100) String participantToken) {
    }
}
