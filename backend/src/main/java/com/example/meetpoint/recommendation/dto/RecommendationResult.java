package com.example.meetpoint.recommendation.dto;

import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 추천 결과 (명세서 18.3). 참여자 출발 좌표는 어떤 필드에도 넣지 않는다 (15.2). 출발지는 "○○역 근처"로만 표시한다.
 *
 * @param status DONE | PARTIAL | FAILED (명세서 14장)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RecommendationResult(
        String status,
        String subpurposeCode,
        Versions versions,
        List<Card> recommendations,
        String commonSummary,
        NoCandidate noCandidateWithinLimits,
        List<Warning> warnings,
        Usage usage,
        Midpoint midpoint) {

    /** 비교 버전(지도상 중간 역)일 때만: 고른 역과, 출발지들의 지리적 중심에서 그 역까지의 직선거리. 중심 좌표는 내보내지 않는다. */
    public record Midpoint(String stationId, String stationName, int distanceMeters) {
    }

    public record Versions(String policyVersion, String scoringVersion, String graphVersion, String analysisVersion,
                           String dataAsOf) {
    }

    /** 이번 추천에서 쓴 외부 호출 수 (명세서 16.3 예산 확인용). */
    public record Usage(String transitProvider, int routeCalls, int routeBudget, int placeSearchCalls) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Card(
            String candidateAreaId,
            String displayName,
            List<String> lines,
            ArrivalPoint arrivalPoint,
            int rank,
            List<Benefit> selectionBenefits,
            Travel travel,
            List<VisitCandidate> visitCandidates,
            double finalScore,
            Scores scores,
            List<Metric> metrics,
            List<ParticipantTravel> participants) {
    }

    /** 1단계 도착 지점 = 역 (출구 방향 보완은 명세서 23.2). */
    public record ArrivalPoint(double lat, double lng, String kind, boolean estimated) {
    }

    /** "이곳을 선택하면" 이점 문구 (명세서 10.11). detail 은 근거 문장. */
    public record Benefit(String code, String text, String detail, Basis basis, List<String> evidencePlaceIds) {
    }

    /** @param comparedTo 비교한 다른 후보의 값 (비교 대상이 없으면 null) */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Basis(String metric, double value, String unit, Double comparedTo, String quality) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Travel(int maxMinutes, int spreadMinutes, String spreadNote, boolean allWithinLimits,
                         List<String> blockedBy, boolean estimated) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    /**
     * @param detailCategory 카카오 분류의 마지막 단계 (예: 냉면, 이탈리안). category 와 같으면 null
     * @param phone          카카오 장소 전화번호 (없으면 null). 영업시간·예약은 제공되지 않아 전화로 확인하도록 안내
     */
    public record VisitCandidate(String placeId, String name, String category, String address, int walkMinutes,
                                 boolean walkEstimated, String placeUrl, List<String> unverified,
                                 String detailCategory, String phone) {
    }

    public record Scores(double activity) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Metric(String code, String label, String group, Double rawValue, String unit, Double score,
                         String status, String quality) {
    }

    /**
     * @param walkingMinutes   총 도보 = 환승 도보(응답) + 처음·마지막 도보(직선거리 추정). 알 수 없으면 null (명세서 4.3)
     * @param walkingEstimated 처음·마지막 도보 추정이 들어갔으면 true (문구에 '약')
     * @param walkNote         도보 제한 판단 경고 (WALK_LIMIT_NEAR, WALK_UNKNOWN 문장, 명세서 10.5)
     * @param originNear       공유용 출발지 표시 ("홍대입구역 근처")
     * @param legs             구간 (1단계는 요청한 사람에게만 보이므로 포함. 4단계에서는 본인 토큰에만, 15.2)
     * @param preference       대중교통 선호 (명세서 4.2)
     * @param preferenceScore  선호 충족도 0~100 (10.3 S_pref, 순위에 쓰지 않는 참고값). 판단 못 하면 null
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ParticipantTravel(String nickname, int durationMinutes, int transferCount, Integer walkingMinutes,
                                    int limitMinutes, boolean withinLimit, List<RouteLeg> legs,
                                    boolean walkingEstimated, String walkNote, String originNear,
                                    String preference, Double preferenceScore,
                                    NearPoint nearPoint, String routeScope) {

        /** 근처 역 좌표·경로 범위 없이 (기존 호출 형식). */
        public ParticipantTravel(String nickname, int durationMinutes, int transferCount, Integer walkingMinutes,
                                 int limitMinutes, boolean withinLimit, List<RouteLeg> legs,
                                 boolean walkingEstimated, String walkNote, String originNear,
                                 String preference, Double preferenceScore) {
            this(nickname, durationMinutes, transferCount, walkingMinutes, limitMinutes, withinLimit, legs,
                    walkingEstimated, walkNote, originNear, preference, preferenceScore, null, null);
        }
    }

    /**
     * 지도에 출발 표시를 찍는 점: 공유용 "○○역 근처"의 역 좌표 (실제 출발 좌표가 아님, D-59).
     * routeScope (모임 결과에서만): FULL = 전체 구간, TRANSIT_ONLY = 처음·마지막 도보를 뺀 탑승 구간만
     */
    public record NearPoint(double lat, double lng) {
    }

    public record NoCandidate(List<String> blockingParticipants, Integer nearestMaxMinutes, String message) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Warning(String code, String message, String candidateAreaId) {
    }
}
