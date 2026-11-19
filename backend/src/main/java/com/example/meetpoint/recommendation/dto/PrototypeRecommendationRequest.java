package com.example.meetpoint.recommendation.dto;

import com.example.meetpoint.purpose.Subpurpose;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 1단계 프로토타입 추천 요청 (동기). 모임·토큰은 4단계에서 붙인다 (stage1-decisions D-17).
 * 출발지는 역 단위로 받는다 (22.9 테스트 방법: "출발지(역 단위)"). 좌표를 받지 않으므로 저장·로그 대상 좌표가 없다.
 */
public record PrototypeRecommendationRequest(
        @NotNull Subpurpose subpurposeCode,
        @NotNull @Size(min = 2, max = 8) List<@Valid @NotNull Participant> participants) {

    /**
     * @param originStationId   출발 역 (GET /api/prototype/stations 의 id)
     * @param maxTravelMinutes  최대 이동시간. 비우면 60분 [가설] (명세서 4.1)
     * @param maxTransfers      최대 환승 (선택)
     * @param maxWalkingMinutes 최대 도보 (선택)
     */
    public record Participant(
            @NotBlank @Size(max = 20) String nickname,
            @NotBlank @Size(max = 16) String originStationId,
            @Min(10) @Max(180) Integer maxTravelMinutes,
            @Min(0) @Max(5) Integer maxTransfers,
            @Min(0) @Max(60) Integer maxWalkingMinutes) {

        public static final int DEFAULT_MAX_TRAVEL_MINUTES = 60;

        public int travelLimit() {
            return maxTravelMinutes == null ? DEFAULT_MAX_TRAVEL_MINUTES : maxTravelMinutes;
        }
    }
}
