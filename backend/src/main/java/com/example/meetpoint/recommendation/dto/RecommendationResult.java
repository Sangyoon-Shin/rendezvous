package com.example.meetpoint.recommendation.dto;

import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 추천 결과 (명세서 18.3). 참여자 출발역 정보는 별도로 반환하지 않는다.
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
        Usage usage) {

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
    public record VisitCandidate(String placeId, String name, String category, String address, int walkMinutes,
                                 boolean walkEstimated, String placeUrl, List<String> unverified) {
    }

    public record Scores(double activity) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Metric(String code, String label, String group, Double rawValue, String unit, Double score,
                         String status, String quality) {
    }

    /** @param walkingMinutes 응답에 있는 도보 (출발·도착이 역이라 환승 도보만, 명세서 4.3) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ParticipantTravel(String nickname, int durationMinutes, int transferCount, Integer walkingMinutes,
                                    int limitMinutes, boolean withinLimit, List<RouteLeg> legs) {
    }

    public record NoCandidate(List<String> blockingParticipants, Integer nearestMaxMinutes, String message) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Warning(String code, String message, String candidateAreaId) {
    }
}
