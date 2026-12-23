package com.example.meetpoint.recommendation.dto;

import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 추천 결과 (명세서 18.3). 참여자 출발 좌표는 어떤 필드에도 넣지 않는다 (15.2). 출발지는 "○○역 근처"로만 표시한다.
 *
 * @param status                DONE | PARTIAL | FAILED (명세서 14장)
 * @param recommendations       "큰 번화가" 보기: 목적 적합도 우선 3곳 (명세서 10.0)
 * @param nearbyRecommendations "가까운 곳" 보기: 같은 실제 경로 결과에서 가장 먼 사람의 시간이 짧은 순 3곳 (D-38).
 *                              비교 버전(중간 역)에는 없음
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
        Midpoint midpoint,
        List<Card> nearbyRecommendations,
        CustomPurposeView customPurpose,
        List<Card> balancedRecommendations) {

    public RecommendationResult(String status, String subpurposeCode, Versions versions, List<Card> recommendations,
                                String commonSummary, NoCandidate noCandidateWithinLimits, List<Warning> warnings,
                                Usage usage, Midpoint midpoint, List<Card> nearbyRecommendations, CustomPurposeView customPurpose) {
        this(status, subpurposeCode, versions, recommendations, commonSummary, noCandidateWithinLimits, warnings,
                usage, midpoint, nearbyRecommendations, customPurpose, null);
    }

    public RecommendationResult withBalanced(List<Card> balanced) {
        return new RecommendationResult(status, subpurposeCode, versions, recommendations, commonSummary,
                noCandidateWithinLimits, warnings, usage, midpoint, nearbyRecommendations, customPurpose, balanced);
    }

    /** 직접 입력 목적이 없는 형식. */
    public RecommendationResult(String status, String subpurposeCode, Versions versions, List<Card> recommendations,
                                String commonSummary, NoCandidate noCandidateWithinLimits, List<Warning> warnings,
                                Usage usage, Midpoint midpoint, List<Card> nearbyRecommendations) {
        this(status, subpurposeCode, versions, recommendations, commonSummary, noCandidateWithinLimits, warnings,
                usage, midpoint, nearbyRecommendations, null);
    }

    /**
     * 직접 입력 목적을 어떻게 썼는지 (D-40). 원문은 넣지 않는다.
     *
     * @param themeLabel 업종 테마 이름 (없으면 null)
     * @param storeBasis 테마 가게 수를 순위에 반영했는지 (false 면 가게 검색에만 씀)
     * @param message    카드 위 안내 문장
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CustomPurposeView(String themeCode, String themeLabel, String keyword, String source,
                                    boolean storeBasis, String message) {
    }

    /** "가까운 곳" 보기가 없는 형식. */
    public RecommendationResult(String status, String subpurposeCode, Versions versions, List<Card> recommendations,
                                String commonSummary, NoCandidate noCandidateWithinLimits, List<Warning> warnings,
                                Usage usage, Midpoint midpoint) {
        this(status, subpurposeCode, versions, recommendations, commonSummary, noCandidateWithinLimits, warnings,
                usage, midpoint, null);
    }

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
            List<ParticipantTravel> participants,
            District district,
            PurposeFitView purposeFit,
            Integer homeLateCount) {

        /** 귀가 판정 없는 형식 (약속 시간이 없는 모임 · 빠른 추천). homeLateCount 는 006-departure-time 이 붙인다. */
        public Card(String candidateAreaId, String displayName, List<String> lines, ArrivalPoint arrivalPoint, int rank,
                    List<Benefit> selectionBenefits, Travel travel, List<VisitCandidate> visitCandidates,
                    double finalScore, Scores scores, List<Metric> metrics, List<ParticipantTravel> participants,
                    District district, PurposeFitView purposeFit) {
            this(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel, visitCandidates,
                    finalScore, scores, metrics, participants, district, purposeFit, null);
        }

        /** 목적 맞는 정도가 없는 형식. */
        public Card(String candidateAreaId, String displayName, List<String> lines, ArrivalPoint arrivalPoint, int rank,
                    List<Benefit> selectionBenefits, Travel travel, List<VisitCandidate> visitCandidates,
                    double finalScore, Scores scores, List<Metric> metrics, List<ParticipantTravel> participants,
                    District district) {
            this(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel, visitCandidates,
                    finalScore, scores, metrics, participants, district, null);
        }

        /** 상권 특징이 없는 형식. */
        public Card(String candidateAreaId, String displayName, List<String> lines, ArrivalPoint arrivalPoint, int rank,
                    List<Benefit> selectionBenefits, Travel travel, List<VisitCandidate> visitCandidates,
                    double finalScore, Scores scores, List<Metric> metrics, List<ParticipantTravel> participants) {
            this(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel, visitCandidates,
                    finalScore, scores, metrics, participants, null, null);
        }

        public Card withDistrict(District d) {
            return new Card(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel,
                    visitCandidates, finalScore, scores, metrics, participants, d, purposeFit, homeLateCount);
        }

        public Card withParticipants(List<ParticipantTravel> ps) {
            return new Card(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel,
                    visitCandidates, finalScore, scores, metrics, ps, district, purposeFit, homeLateCount);
        }

        public Card withPurposeFit(PurposeFitView f) {
            return new Card(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel,
                    visitCandidates, finalScore, scores, metrics, participants, district, f, homeLateCount);
        }

        /** 사람별 출발 · 귀가(timing)를 붙인 참여자와 귀가 마감을 못 지키는 사람 수 (006-departure-time). */
        public Card withTiming(List<ParticipantTravel> ps, Integer lateCount) {
            return new Card(candidateAreaId, displayName, lines, arrivalPoint, rank, selectionBenefits, travel,
                    visitCandidates, finalScore, scores, metrics, ps, district, purposeFit, lateCount);
        }
    }

    /**
     * 모임 목적과 맞는 정도 (D-41). 순위에 쓴 목적 점수와 지표로 만든 규칙 문장.
     *
     * @param level      GOOD | OK | WEAK
     * @param headline   "식사 모임에 잘 맞아요"
     * @param reasons    근거 (최대 3개)
     * @param topPercent 추천 범위 역 중 목적 점수 상위 몇 % (모르면 null)
     * @param activityTopPercent 상권 활성도 상위 몇 % (수도권 역 중, 모르면 null). 화면이 5단계 막대로 보인다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PurposeFitView(String level, String headline, List<String> reasons, Integer topPercent,
                                 Integer activityTopPercent) {
    }

    /**
     * 상권 특징 (D-39): 도착점이 속한 상권의 강점과 잘 맞는 목적. 공공 상가 데이터 기반 규칙 문장.
     *
     * @param name     상권 이름 (예: "부평역 일대")
     * @param purposes 잘 맞는 목적 (최대 2개)
     */
    public record District(String name, String description, List<String> purposes) {

        public static District of(com.example.meetpoint.area.DistrictProfile p) {
            return p == null ? null : new District(p.name(), p.description(), p.purposes());
        }
    }

    /**
     * 도착 지점 (D-36). kind = STATION(역) | AREA(역에서 걸어가는 상권 중심, estimated = true).
     *
     * @param walkFromStationMinutes AREA 일 때 역에서 상권 중심까지 도보 추정 (분)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ArrivalPoint(double lat, double lng, String kind, boolean estimated, Double walkFromStationMinutes,
                               WalkCourse walkCourse) {
        public ArrivalPoint(double lat, double lng, String kind, boolean estimated, Double walkFromStationMinutes) {
            this(lat, lng, kind, estimated, walkFromStationMinutes, null);
        }

        public ArrivalPoint(double lat, double lng, String kind, boolean estimated) {
            this(lat, lng, kind, estimated, null);
        }

        public static ArrivalPoint of(com.example.meetpoint.area.StationArea a) {
            return a.areaShifted()
                    ? new ArrivalPoint(a.destLat(), a.destLon(), "AREA", true, a.arrivalWalkMinutes())
                    : new ArrivalPoint(a.lat(), a.lon(), "STATION", false, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WalkCourse(String name, String meetingPoint, Integer distanceMeters, Integer minutes,
                             String shape, Boolean connectedPath, String guideUrl) {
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

        public VisitCandidate(String placeId, String name, String category, String address, int walkMinutes,
                              boolean walkEstimated, String placeUrl, List<String> unverified) {
            this(placeId, name, category, address, walkMinutes, walkEstimated, placeUrl, unverified, null, null);
        }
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
                                    NearPoint nearPoint, String routeScope, Timing timing) {

        /** 출발 · 귀가 시각 없이 (약속 시간이 없는 모임 · 빠른 추천). */
        public ParticipantTravel(String nickname, int durationMinutes, int transferCount, Integer walkingMinutes,
                                 int limitMinutes, boolean withinLimit, List<RouteLeg> legs,
                                 boolean walkingEstimated, String walkNote, String originNear,
                                 String preference, Double preferenceScore, NearPoint nearPoint, String routeScope) {
            this(nickname, durationMinutes, transferCount, walkingMinutes, limitMinutes, withinLimit, legs,
                    walkingEstimated, walkNote, originNear, preference, preferenceScore, nearPoint, routeScope, null);
        }

        public ParticipantTravel withTiming(Timing t) {
            return new ParticipantTravel(nickname, durationMinutes, transferCount, walkingMinutes, limitMinutes,
                    withinLimit, legs, walkingEstimated, walkNote, originNear, preference, preferenceScore, nearPoint,
                    routeScope, t);
        }

        /** 근처 역 좌표·경로 범위 없이 (기존 호출 형식). */
        public ParticipantTravel(String nickname, int durationMinutes, int transferCount, Integer walkingMinutes,
                                 int limitMinutes, boolean withinLimit, List<RouteLeg> legs,
                                 boolean walkingEstimated, String walkNote, String originNear,
                                 String preference, Double preferenceScore) {
            this(nickname, durationMinutes, transferCount, walkingMinutes, limitMinutes, withinLimit, legs,
                    walkingEstimated, walkNote, originNear, preference, preferenceScore, null, null);
        }
    }

    /** 약속 날짜 00:00 기준 시각. dayOffset −1 = 전날, +1 = 다음 날 (006-departure-time). */
    public record ClockTime(String time, int dayOffset) {
    }

    /**
     * 확정된 약속 시간 기준 출발 · 귀가 (006-departure-time contracts 3). 귀가 판정은 표시만 하고 순위에 쓰지 않는다.
     *
     * @param homeStatus NONE(마감 없음) · OK · LATE
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Timing(ClockTime leaveBy, ClockTime homeArrival, String homeBy, String homeStatus,
                         Integer lateMinutes, ClockTime leaveVenueBy) {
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
