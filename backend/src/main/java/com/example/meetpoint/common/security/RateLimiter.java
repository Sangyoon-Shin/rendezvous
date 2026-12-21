package com.example.meetpoint.common.security;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * IP 당 요청 제한 (명세서 15.1 "링크 생성·참여 엔드포인트에 IP당 요청 제한"). 메모리, 슬라이딩 윈도.
 * IP 는 메모리에만 잠깐 두고 로그·DB 에 남기지 않는다.
 * 프록시 뒤에서는 Tomcat 이 X-Forwarded-For 로 실제 IP 를 넣어 준다 (server.forward-headers-strategy, 2026-12-02 점검 B-6).
 */
@Component
public class RateLimiter {

    public enum Action {
        /** 모임 만들기: 시간당 20회 [가설] */
        CREATE_MEETING(20, Duration.ofHours(1)),
        /** 참여자 등록: 시간당 60회 [가설] */
        JOIN_MEETING(60, Duration.ofHours(1)),
        /** 직접 입력 목적 해석 (LLM 을 부를 수 있음, D-40): 시간당 60회 [가설] */
        INTERPRET_PURPOSE(60, Duration.ofHours(1)),
        /** 추천 역 근처 장소 검색 (카카오 장소 API, R-43): 시간당 120회 [가설] */
        SEARCH_NEARBY(120, Duration.ofHours(1)),
        /** 가게 사진 (카카오 이미지 검색, 가게 카드마다 1회): 시간당 600회 [가설] */
        PLACE_PHOTO(600, Duration.ofHours(1)),
        /** 상권 소개글 (LLM, 역 · 목적마다 서버 메모리에 한 번만 만든다): 시간당 120회 [가설] */
        AREA_STORY(120, Duration.ofHours(1)),
        /**
         * 추천 시작 (빠른 추천·비교 버전·모임 추천 공통, 카카오 경로 약 16회씩): 시간당 8회 [가설].
         * 한 사람이 하루 경로 한도를 다 써서 모두가 "내일 다시"를 보는 것을 막는다 (2026-12-02 점검 B-5).
         * 개발 PC 에서 자주 시험할 때는 RATE_LIMIT_RECOMMEND_PER_HOUR 로 올린다.
         */
        RECOMMEND(8, Duration.ofHours(1)),
        /** 출발지 검색 (역 목록 → 카카오 장소·주소, 입력 250ms 뒤 호출): 시간당 300회 [가설] */
        SEARCH_LOCATION(300, Duration.ofHours(1)),
        /** 카카오 로그인 시작 (001-member FR-027): 시간당 30회 [가설] */
        LOGIN_START(30, Duration.ofHours(1)),
        /** 회원 정보 · 내 장소 변경, 탈퇴 (001-member FR-027): 시간당 120회 [가설] */
        MEMBER_WRITE(120, Duration.ofHours(1)),
        /** "더 하고 싶은 말" 미리보기 (GMS 크레딧, W-7): 시간당 30회 [가설] */
        NL_CONDITIONS(30, Duration.ofHours(1)),
        /** 시간 조율 저장 (방식 · 후보 · 가능 시간 · 참석 · 확정, W-5 research R9): 시간당 120회 [가설] */
        SCHEDULE_WRITE(120, Duration.ofHours(1)),
        /** 귀가 마감 저장 (W-8): 시간당 60회 [가설] */
        HOME_BY_WRITE(60, Duration.ofHours(1)),
        /** 확정 장소까지 경로 조회 (W-8, 캐시가 없을 때만, 사람당 1회): 시간당 60회 [가설] */
        DEPARTURE_ROUTE(60, Duration.ofHours(1)),
        /** 친구 요청 · 수락 · 그룹 · 초대 (W-4): 시간당 60회 [가설]. 친구 코드 무작위 대입도 함께 막는다 */
        FRIEND_WRITE(60, Duration.ofHours(1));

        final int max;
        final Duration window;

        Action(int max, Duration window) {
            this.max = max;
            this.window = window;
        }
    }

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int recommendMax;
    private final int conditionsMax;
    private final int purposeMax;
    private int friendMax = Action.FRIEND_WRITE.max;

    public RateLimiter() {
        this(Clock.systemUTC());
    }

    @Autowired
    public RateLimiter(@Value("${app.rate-limit.recommend-per-hour:8}") int recommendPerHour,
                       @Value("${app.rate-limit.nl-conditions-per-hour:30}") int conditionsPerHour,
                       @Value("${app.rate-limit.interpret-purpose-per-hour:60}") int purposePerHour) {
        this(Clock.systemUTC(), recommendPerHour, conditionsPerHour, purposePerHour);
    }

    RateLimiter(Clock clock) {
        this(clock, Action.RECOMMEND.max);
    }

    RateLimiter(Clock clock, int recommendPerHour) {
        this(clock, recommendPerHour, Action.NL_CONDITIONS.max, Action.INTERPRET_PURPOSE.max);
    }

    /** AI 두 가지는 평가 세트(tools/ai-eval)를 돌릴 때만 설정으로 늘린다. 운영 기본값은 그대로. */
    RateLimiter(Clock clock, int recommendPerHour, int conditionsPerHour, int purposePerHour) {
        this.clock = clock;
        this.recommendMax = Math.max(1, recommendPerHour);
        this.conditionsMax = Math.max(1, conditionsPerHour);
        this.purposeMax = Math.max(1, purposePerHour);
    }

    /** 친구 쓰기 상한 (W-4). 운영 기본 60, 자동 테스트만 설정으로 늘린다 (테스트들이 같은 IP 를 쓰기 때문). */
    @Autowired
    void setFriendWritePerHour(@Value("${app.rate-limit.friend-write-per-hour:60}") int perHour) {
        this.friendMax = Math.max(1, perHour);
    }

    private int max(Action action) {
        return switch (action) {
            case RECOMMEND -> recommendMax;
            case NL_CONDITIONS -> conditionsMax;
            case INTERPRET_PURPOSE -> purposeMax;
            case FRIEND_WRITE -> friendMax;
            default -> action.max;
        };
    }

    public void check(Action action, String clientIp) {
        long now = clock.millis();
        long since = now - action.window.toMillis();
        Deque<Long> q = hits.computeIfAbsent(action + ":" + (clientIp == null ? "?" : clientIp), k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < since) {
                q.pollFirst();
            }
            if (q.size() >= max(action)) {
                long waitMinutes = Math.max(1, (q.peekFirst() + action.window.toMillis() - now + 59_999) / 60_000);
                throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, message(action, max(action), waitMinutes));
            }
            q.addLast(now);
        }
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> e.getValue().isEmpty());
        }
    }

    static String message(Action action, int max, long waitMinutes) {
        if (action == Action.RECOMMEND) {
            return "추천을 너무 자주 요청했어요. 한 시간에 " + max + "번까지 받을 수 있어요. 약 "
                    + waitMinutes + "분 뒤 다시 시도해 주세요.";
        }
        return "요청이 너무 잦아요. 약 " + waitMinutes + "분 뒤 다시 시도해 주세요.";
    }
}
