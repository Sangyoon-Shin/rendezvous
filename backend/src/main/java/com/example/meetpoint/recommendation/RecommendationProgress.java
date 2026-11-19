package com.example.meetpoint.recommendation;

/**
 * 추천 계산 진행 알림 (명세서 14장 progress). 동기 호출은 {@link #NONE} 을 쓴다.
 * 여러 경로 조회 스레드에서 호출될 수 있으므로 구현은 스레드 안전해야 한다.
 */
public interface RecommendationProgress {

    /** 화면 단계: 대기 → 후보 역 추정 → 실제 경로 확인 → 가게·이점 정리 → 끝 */
    enum Stage { QUEUED, ESTIMATING, ROUTING, PLACES, DONE }

    default void stage(Stage stage) {
    }

    /** 실제 경로 조회 진행 (도보로 처리한 짝은 세지 않는다). */
    default void routes(int done, int total) {
    }

    RecommendationProgress NONE = new RecommendationProgress() {
    };
}
