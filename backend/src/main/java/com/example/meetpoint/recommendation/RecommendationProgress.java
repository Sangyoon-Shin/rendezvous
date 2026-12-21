package com.example.meetpoint.recommendation;

import java.util.List;

/**
 * 추천 계산 진행 알림 (명세서 14장 progress)과 기록용 후보 결과. 동기 호출은 {@link #NONE} 을 쓴다.
 * 여러 경로 조회 스레드에서 호출될 수 있으므로 구현은 스레드 안전해야 한다.
 */
public interface RecommendationProgress {

    /** 화면 단계: 대기 → 후보 역 추정 → 실제 경로 확인 → 가게·이점 정리 → 끝 */
    enum Stage { QUEUED, ESTIMATING, ROUTING, PLACES, DONE }

    /**
     * 축소 단계에 남은 후보 하나의 결과 (DB 기록용, 우리가 계산한 값만 — 명세서 17.4).
     *
     * @param estimatedMinutes 참여자 순서대로 그래프 추정 시간 (화면에 보이지 않음, 8.5)
     * @param rank             결과 카드 순위. 제외면 null
     * @param excludedReason   BLOCKED_BY_LIMIT · ROUTE_NOT_FOUND 등 경로 실패 코드 · NOT_SELECTED. 결과에 있으면 null
     * @param benefitCodes     우리 지표만으로 판정한 이점 문구 코드 (카카오 환승 수로 정한 ONE_RIDE_FOR_ALL 제외)
     * @param nearbyRank       "가까운 곳" 보기 순위 (D-38). 없으면 null
     * @param finalScore       큰 번화가 순위에 쓴 목적 적합도 (D-62). 제한을 통과하지 못해 순위에 들지 않았으면 null
     */
    record CandidateOutcome(String stationGroupId, double[] estimatedMinutes, double scoreA, Integer rank,
                            String excludedReason, List<String> benefitCodes, Integer nearbyRank, Double finalScore, Integer balancedRank) {

        public CandidateOutcome(String stationGroupId, double[] estimatedMinutes, double scoreA, Integer rank,
                                String excludedReason, List<String> benefitCodes) {
            this(stationGroupId, estimatedMinutes, scoreA, rank, excludedReason, benefitCodes, null, null, null);
        }
    }

    default void stage(Stage stage) {
    }

    /** 실제 경로 조회 진행 (도보로 처리한 짝은 세지 않는다). */
    default void routes(int done, int total) {
    }

    /** 계산이 끝날 때 한 번: 축소 후보 전체의 결과. */
    default void candidates(List<CandidateOutcome> outcomes) {
    }

    RecommendationProgress NONE = new RecommendationProgress() {
    };
}
