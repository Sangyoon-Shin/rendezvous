package com.example.meetpoint.departure;

import com.example.meetpoint.recommendation.dto.RecommendationResult.ClockTime;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Map;

/** 귀가 마감 · 출발 · 귀가 API 형식 (specs/006-departure-time contracts/api.md). */
public final class DepartureDtos {

    private DepartureDtos() {
    }

    /** @param homeBy "HH:mm" 30분 단위, null 이면 지움 */
    public record HomeByRequest(@Pattern(regexp = "^\\d{2}:\\d{2}$", message = "시각은 HH:mm 형식이에요.") String homeBy) {
    }

    public record HomeByView(long participantId, String homeBy) {
    }

    /**
     * 사람별 줄 (contracts 2). status 가 OK 가 아니면 시각 칸이 없다.
     *
     * @param attendance 방장이 정하기 모드의 참석 표시 (YES · NO · null)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DepartureRow(long participantId, String nickname, boolean me, String status, Integer travelMinutes,
                               Boolean estimated, ClockTime leaveBy, ClockTime homeArrival, String homeBy,
                               String homeStatus, Integer lateMinutes, ClockTime leaveVenueBy,
                               Boolean deadlineBeforeEnd, String attendance) {
    }

    /**
     * @param reason  ready=false 일 때 NO_TIME · NO_PLACE
     * @param homeBys 참여자 id → 귀가 마감 "HH:mm" (없으면 null) — 입력 칸을 채우는 데 쓴다 (ready 와 무관)
     * @param source  RECOMMENDATION · ROUTE · ESTIMATE (확인용)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeparturesView(boolean ready, String reason, Map<Long, String> homeBys, String date, String start,
                                 String end, String placeName, String source, List<DepartureRow> rows) {
    }

    /**
     * 확정한 곳까지 모두의 경로. 추천 결과 카드와 같은 모양이라 화면은 추천 때와 같은 지도를 쓴다.
     *
     * @param card ready=false (장소 확정 전)면 없음
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ConfirmedRouteView(boolean ready, com.example.meetpoint.recommendation.dto.RecommendationResult.Card card) {
    }
}
