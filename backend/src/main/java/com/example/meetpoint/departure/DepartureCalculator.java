package com.example.meetpoint.departure;

import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Card;
import com.example.meetpoint.recommendation.dto.RecommendationResult.ClockTime;
import com.example.meetpoint.recommendation.dto.RecommendationResult.ParticipantTravel;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Timing;
import java.util.List;
import java.util.Map;

/**
 * 출발 · 귀가 시각 계산 (specs/006-departure-time research R4, D-81). 외부 호출 · DB 없는 순수 함수.
 * 시각은 약속 날짜 00:00 기준 분이다(음수 = 전날, 1440 이상 = 다음 날).
 * 이동 시간은 평소 기준이라 막차 · 배차는 반영하지 않는다(경로 API 가 출발 시각을 받지 않음).
 */
public final class DepartureCalculator {

    /** 출발 여유 [가설] */
    public static final int BUFFER_MINUTES = 10;
    /** 표시 반올림 단위 [가설] */
    public static final int ROUND_MINUTES = 5;
    static final int DAY = 24 * 60;

    public enum HomeStatus { NONE, OK, LATE }

    /**
     * @param leaveBy           늦어도 출발 (5분 내림)
     * @param homeArrival       집 도착 예상 (돌아가는 시간 = 갈 때 [가설], 5분 올림)
     * @param deadline          해석한 귀가 마감 (없으면 null)
     * @param lateMinutes       LATE 일 때 늦는 분
     * @param leaveVenueBy      LATE 일 때 약속 장소에서 일어나야 할 시각 (5분 내림)
     * @param deadlineBeforeEnd 마감이 약속 끝보다 이른가
     */
    public record Result(int travelMinutes, int leaveBy, int homeArrival, Integer deadline, HomeStatus homeStatus,
                         Integer lateMinutes, Integer leaveVenueBy, boolean deadlineBeforeEnd) {
    }

    private DepartureCalculator() {
    }

    /**
     * @param start  약속 시작 (분)
     * @param end    약속 끝 (분)
     * @param travel 이동 시간 (분)
     * @param homeBy 귀가 마감 (자정부터 분, 없으면 null)
     */
    public static Result compute(int start, int end, int travel, Integer homeBy) {
        int leaveBy = floor(start - travel - BUFFER_MINUTES);
        int homeArrival = ceil(end + travel);
        if (homeBy == null) {
            return new Result(travel, leaveBy, homeArrival, null, HomeStatus.NONE, null, null, false);
        }
        int deadline = deadline(start, homeBy);
        if (homeArrival <= deadline) {
            return new Result(travel, leaveBy, homeArrival, deadline, HomeStatus.OK, null, null, deadline < end);
        }
        return new Result(travel, leaveBy, homeArrival, deadline, HomeStatus.LATE, homeArrival - deadline,
                floor(deadline - travel), deadline < end);
    }

    /** 마감이 약속 시작과 같거나 이르면 다음 날로 본다 [가설] (예: 약속 18:00, 마감 01:00 → 25:00). */
    static int deadline(int start, int homeBy) {
        return homeBy <= start ? homeBy + DAY : homeBy;
    }

    static int floor(int minutes) {
        return Math.floorDiv(minutes, ROUND_MINUTES) * ROUND_MINUTES;
    }

    static int ceil(int minutes) {
        return -Math.floorDiv(-minutes, ROUND_MINUTES) * ROUND_MINUTES;
    }

    /** 기준 분 → "HH:mm" + 날짜 차이. */
    public static ClockTime clock(int minutes) {
        int day = Math.floorDiv(minutes, DAY);
        int m = Math.floorMod(minutes, DAY);
        return new ClockTime(String.format("%02d:%02d", m / 60, m % 60), day);
    }

    public static String hhmm(int minutes) {
        return String.format("%02d:%02d", minutes / 60, minutes % 60);
    }

    /** 화면 · 응답용 형태. */
    public static Timing timing(Result r, Integer homeBy) {
        return new Timing(clock(r.leaveBy()), clock(r.homeArrival()), homeBy == null ? null : hhmm(homeBy),
                r.homeStatus().name(), r.lateMinutes(), r.leaveVenueBy() == null ? null : clock(r.leaveVenueBy()));
    }

    /**
     * 추천 결과 카드의 참여자 이동마다 출발 · 귀가를 붙이고, 카드마다 마감을 못 지키는 사람 수를 센다 (R2).
     * 순위 · 점수 · 후보는 그대로다(사용자 결정: 표시만). 닉네임이 지금 참여자에 없으면 붙이지 않는다.
     *
     * @param homeByByNickname 지금 참여자 닉네임 → 귀가 마감 (마감 없는 사람은 키만 있고 값 null)
     */
    public static RecommendationResult decorate(RecommendationResult r, int start, int end,
                                                Map<String, Integer> homeByByNickname) {
        if (r == null || r.recommendations() == null) {
            return r;
        }
        return new RecommendationResult(r.status(), r.subpurposeCode(), r.versions(),
                decorate(r.recommendations(), start, end, homeByByNickname), r.commonSummary(),
                r.noCandidateWithinLimits(), r.warnings(), r.usage(), r.midpoint(),
                r.nearbyRecommendations() == null ? null
                        : decorate(r.nearbyRecommendations(), start, end, homeByByNickname),
                r.customPurpose(), r.balancedRecommendations() == null ? null
                        : decorate(r.balancedRecommendations(), start, end, homeByByNickname));
    }

    private static List<Card> decorate(List<Card> cards, int start, int end, Map<String, Integer> homeBy) {
        return cards.stream().map(c -> {
            int late = 0;
            List<ParticipantTravel> ps = new java.util.ArrayList<>();
            for (ParticipantTravel t : c.participants()) {
                if (!homeBy.containsKey(t.nickname())) {
                    ps.add(t);
                    continue;
                }
                Integer by = homeBy.get(t.nickname());
                Result res = compute(start, end, t.durationMinutes(), by);
                if (res.homeStatus() == HomeStatus.LATE) {
                    late++;
                }
                ps.add(t.withTiming(timing(res, by)));
            }
            return c.withTiming(List.copyOf(ps), late);
        }).toList();
    }
}
