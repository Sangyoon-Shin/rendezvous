package com.example.meetpoint.recommendation.dto;

import com.example.meetpoint.purpose.PurposeInterpreter;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.transit.preference.TransitPreference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
        @Valid CustomPurpose customPurpose,
        @Size(max = 30) List<@NotBlank @Size(max = 16) String> excludeStationIds) {

    /** 직접 입력 목적 있고 제외 없는 형식. */
    public PrototypeRecommendationRequest(Subpurpose subpurposeCode, List<Participant> participants,
                                          CustomPurpose customPurpose) {
        this(subpurposeCode, participants, customPurpose, null);
    }

    /** 제외만 있는 형식 (D-57). */
    public PrototypeRecommendationRequest(Subpurpose subpurposeCode, List<Participant> participants,
                                          List<String> excludeStationIds) {
        this(subpurposeCode, participants, null, excludeStationIds);
    }

    /** 직접 입력 목적·제외 없는 형식. */
    public PrototypeRecommendationRequest(Subpurpose subpurposeCode, List<Participant> participants) {
        this(subpurposeCode, participants, null, null);
    }

    /** 후보에서 뺄 역 묶음 id (D-57 "이 후보 빼고 다시"·"다른 후보 보기"). 없으면 빈 목록. */
    public List<String> excluded() {
        return excludeStationIds == null ? List.of() : excludeStationIds;
    }

    /**
     * 직접 입력 목적의 해석 결과 (D-40, POST /api/prototype/purposes/interpret). 입력 원문은 받지 않는다.
     * 순위의 기본 목적은 {@code subpurposeCode} 에 해석된 목적을 넣어 보낸다.
     *
     * @param themeCode 업종 테마 코드 (사전, 없으면 null)
     * @param keyword   가게 검색어 (없으면 null)
     * @param source    DICTIONARY | LLM | FALLBACK
     */
    public record CustomPurpose(
            @Size(max = 24) @Pattern(regexp = "[a-z]+") String themeCode,
            @Size(max = 20) @Pattern(regexp = PurposeInterpreter.KEYWORD_REGEX) String keyword,
            @Pattern(regexp = "DICTIONARY|LLM|FALLBACK") String source) {
    }

    /**
     * @param origin            실제 출발 장소 (GET /api/locations/search 결과). origin 과 originStationId 중 하나
     * @param originStationId   출발 역 id (GET /api/prototype/stations)
     * @param maxTravelMinutes  최대 이동시간. 비우면 45분 [가설] (명세서 4.1, D-52)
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

        public static final int DEFAULT_MAX_TRAVEL_MINUTES = 45;   // D-52 (기존 60)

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
