package com.example.meetpoint.departure;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.departure.DepartureCalculator.HomeStatus;
import com.example.meetpoint.departure.DepartureCalculator.Result;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Card;
import com.example.meetpoint.recommendation.dto.RecommendationResult.ClockTime;
import com.example.meetpoint.recommendation.dto.RecommendationResult.ParticipantTravel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 출발 · 귀가 계산 (specs/006-departure-time research R4, SC-002). 손 계산 값과 비교한다. */
class DepartureCalculatorTest {

    private static int t(String hhmm) {
        String[] p = hhmm.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }

    @Test
    void 기본_마감_안() {
        // 약속 18:00 ~ 21:00, 이동 40분, 마감 23:00 → 17:10 출발, 21:40 도착, 마감 안
        Result r = DepartureCalculator.compute(t("18:00"), t("21:00"), 40, t("23:00"));
        assertThat(r.leaveBy()).isEqualTo(t("17:10"));
        assertThat(r.homeArrival()).isEqualTo(t("21:40"));
        assertThat(r.homeStatus()).isEqualTo(HomeStatus.OK);
        assertThat(r.lateMinutes()).isNull();
        assertThat(r.deadlineBeforeEnd()).isFalse();
    }

    @Test
    void 마감_못_지킴과_일어날_시각() {
        // 이동 50분, 마감 21:30 → 21:50 도착, 20분 늦음, 20:40 에 일어나야
        Result r = DepartureCalculator.compute(t("18:00"), t("21:00"), 50, t("21:30"));
        assertThat(r.homeStatus()).isEqualTo(HomeStatus.LATE);
        assertThat(r.lateMinutes()).isEqualTo(20);
        assertThat(r.leaveVenueBy()).isEqualTo(t("20:40"));
        assertThat(r.leaveBy()).isEqualTo(t("17:00"));
    }

    @Test
    void 마감_없음() {
        Result r = DepartureCalculator.compute(t("18:00"), t("21:00"), 40, null);
        assertThat(r.homeStatus()).isEqualTo(HomeStatus.NONE);
        assertThat(r.deadline()).isNull();
    }

    @Test
    void 반올림_출발은_내림_도착은_올림() {
        // 이동 43분: 18:00 − 43 − 10 = 17:07 → 17:05, 21:00 + 43 = 21:43 → 21:45
        Result r = DepartureCalculator.compute(t("18:00"), t("21:00"), 43, null);
        assertThat(r.leaveBy()).isEqualTo(t("17:05"));
        assertThat(r.homeArrival()).isEqualTo(t("21:45"));
    }

    @Test
    void 자정_넘김과_마감_다음_날() {
        // 약속 20:00 ~ 24:00, 이동 40분 → 다음 날 00:40 도착. 마감 01:00 은 다음 날로 해석 → 마감 안
        Result r = DepartureCalculator.compute(t("20:00"), 1440, 40, t("01:00"));
        assertThat(r.homeArrival()).isEqualTo(1440 + 40);
        assertThat(r.deadline()).isEqualTo(1440 + 60);
        assertThat(r.homeStatus()).isEqualTo(HomeStatus.OK);
        assertThat(DepartureCalculator.clock(r.homeArrival())).isEqualTo(new ClockTime("00:40", 1));
        // 마감 00:30 → 10분 늦음
        assertThat(DepartureCalculator.compute(t("20:00"), 1440, 40, t("00:30")).lateMinutes()).isEqualTo(10);
    }

    @Test
    void 이른_약속은_전날_출발() {
        // 약속 00:30 ~ 02:00, 이동 50분 → 전날 23:30 출발
        Result r = DepartureCalculator.compute(t("00:30"), t("02:00"), 50, null);
        assertThat(DepartureCalculator.clock(r.leaveBy())).isEqualTo(new ClockTime("23:30", -1));
    }

    @Test
    void 마감이_약속_끝보다_이름() {
        // 약속 18:00 ~ 21:00, 마감 20:00 (시작보다 늦으니 같은 날) → 끝보다 이름 + 늦음
        Result r = DepartureCalculator.compute(t("18:00"), t("21:00"), 30, t("20:00"));
        assertThat(r.deadlineBeforeEnd()).isTrue();
        assertThat(r.homeStatus()).isEqualTo(HomeStatus.LATE);
        assertThat(r.leaveVenueBy()).isEqualTo(t("19:30"));
    }

    @Test
    void 추천_카드에_붙이기_순서는_그대로() {
        ParticipantTravel ga = travel("가영", 40);
        ParticipantTravel na = travel("나영", 50);
        ParticipantTravel gone = travel("떠난사람", 30);
        Card first = card("A", 1, List.of(ga, na, gone));
        Card second = card("B", 2, List.of(travel("가영", 20), travel("나영", 25)));
        RecommendationResult r = new RecommendationResult("DONE", "MEAL", null, List.of(first, second), null, null,
                List.of(), null, null, null, null);
        Map<String, Integer> homeBy = new HashMap<>();
        homeBy.put("가영", null);
        homeBy.put("나영", t("21:30"));

        RecommendationResult out = DepartureCalculator.decorate(r, t("18:00"), t("21:00"), homeBy);

        assertThat(out.recommendations()).extracting(Card::candidateAreaId).containsExactly("A", "B");
        Card a = out.recommendations().get(0);
        assertThat(a.homeLateCount()).isEqualTo(1);
        assertThat(a.participants().get(0).timing().leaveBy()).isEqualTo(new ClockTime("17:10", 0));
        assertThat(a.participants().get(0).timing().homeStatus()).isEqualTo("NONE");
        assertThat(a.participants().get(1).timing().homeStatus()).isEqualTo("LATE");
        assertThat(a.participants().get(1).timing().homeBy()).isEqualTo("21:30");
        assertThat(a.participants().get(2).timing()).isNull();   // 지금 참여자가 아님
        assertThat(out.recommendations().get(1).homeLateCount()).isZero();
    }

    private static ParticipantTravel travel(String name, int minutes) {
        return new ParticipantTravel(name, minutes, 1, 5, 60, true, List.of(), false, null, "○○역 근처",
                "OPTIMAL", null);
    }

    private static Card card(String id, int rank, List<ParticipantTravel> ps) {
        return new Card(id, id + "역", List.of(), null, rank, List.of(), null, List.of(), 80.0, null, List.of(), ps);
    }
}
