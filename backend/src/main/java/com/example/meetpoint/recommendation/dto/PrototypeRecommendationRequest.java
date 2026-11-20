package com.example.meetpoint.recommendation.dto;

import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.transit.preference.TransitPreference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 1단계 프로토타입 추천 요청 (동기). 모임·토큰은 4단계에서 붙인다 (stage1-decisions D-17).
 *
 * <p>출발지는 실제 출발 장소 좌표({@code origin})로 받는다 (명세서 3.4, D-25). 역 id({@code originStationId})도
 * 받는다 (기준 결과 재현용). 좌표는 이 요청을 계산하는 동안만 쓰고 저장·로그·응답에 넣지 않는다 (15.2).
 */
public record PrototypeRecommendationRequest(
        @NotNull Subpurpose subpurposeCode,
        @NotNull @Size(min = 2, max = 8) List<@Valid @NotNull Participant> participants,
        @Size(max = 30) List<@NotBlank @Size(max = 16) String> excludeStationIds) {

    /** 제외 없이 (기존 호출 형식). */
    public PrototypeRecommendationRequest(Subpurpose subpurposeCode, List<Participant> participants) {
        this(subpurposeCode, participants, null);
    }

    /** 후보에서 뺄 역 묶음 id (D-40 "이 후보 빼고 다시"·"다른 후보 보기"). 없으면 빈 목록. */
    public List<String> excluded() {
        return excludeStationIds == null ? List.of() : excludeStationIds;
    }

    /**
     * @param origin            실제 출발 장소 (GET /api/locations/search 결과). origin 과 originStationId 중 하나
     * @param originStationId   출발 역 id (GET /api/prototype/stations)
     * @param maxTravelMinutes  최대 이동시간. 비우면 45분 [가설] (명세서 4.1, D-35)
     * @param maxTransfers      최대 환승 (선택)
     * @param maxWalkingMinutes 최대 도보 (선택, 명세서 10.5)
     * @param preference        대중교통 선호 (선택, 비우면 OPTIMAL — 명세서 4.2)
     */
    public record Participant(
            @NotBlank @Size(max = 20) String nickname,
            @Valid Origin origin,
            @Size(max = 16) String originStationId,
            @Min(10) @Max(180) Integer maxTravelMinutes,
            @Min(0) @Max(5) Integer maxTransfers,
            @Min(0) @Max(60) Integer maxWalkingMinutes,
            TransitPreference preference) {

        public static final int DEFAULT_MAX_TRAVEL_MINUTES = 45;   // D-35 (기존 60)

        /** 선호 없는 형식 (OPTIMAL). */
        public Participant(String nickname, Origin origin, String originStationId, Integer maxTravelMinutes,
                           Integer maxTransfers, Integer maxWalkingMinutes) {
            this(nickname, origin, originStationId, maxTravelMinutes, maxTransfers, maxWalkingMinutes, null);
        }

        /** 역 id 로 받는 짧은 형식 (기준 결과 도구·테스트용). */
        public Participant(String nickname, String originStationId, Integer maxTravelMinutes, Integer maxTransfers,
                           Integer maxWalkingMinutes) {
            this(nickname, null, originStationId, maxTravelMinutes, maxTransfers, maxWalkingMinutes, null);
        }

        public TransitPreference preferenceOrDefault() {
            return preference == null ? TransitPreference.OPTIMAL : preference;
        }

        public int travelLimit() {
            return maxTravelMinutes == null ? DEFAULT_MAX_TRAVEL_MINUTES : maxTravelMinutes;
        }
    }

    /** @param label 화면에 보인 이름 (응답·로그에는 쓰지 않음) */
    public record Origin(
            @Size(max = 100) String label,
            @NotNull @DecimalMin("33.0") @DecimalMax("39.0") Double lat,
            @NotNull @DecimalMin("124.0") @DecimalMax("132.0") Double lng) {
    }
}
