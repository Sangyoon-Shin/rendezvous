package com.example.meetpoint.common.security;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * IP 당 요청 제한 (명세서 15.1 "링크 생성·참여 엔드포인트에 IP당 요청 제한"). 메모리, 슬라이딩 윈도.
 * IP 는 메모리에만 잠깐 두고 로그·DB 에 남기지 않는다.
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
        SEARCH_NEARBY(120, Duration.ofHours(1));

        final int max;
        final Duration window;

        Action(int max, Duration window) {
            this.max = max;
            this.window = window;
        }
    }

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final Clock clock;

    public RateLimiter() {
        this(Clock.systemUTC());
    }

    RateLimiter(Clock clock) {
        this.clock = clock;
    }

    public void check(Action action, String clientIp) {
        long now = clock.millis();
        long since = now - action.window.toMillis();
        Deque<Long> q = hits.computeIfAbsent(action + ":" + (clientIp == null ? "?" : clientIp), k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < since) {
                q.pollFirst();
            }
            if (q.size() >= action.max) {
                throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "요청이 너무 잦아요. 잠시 후 다시 시도해 주세요.");
            }
            q.addLast(now);
        }
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> e.getValue().isEmpty());
        }
    }
}
