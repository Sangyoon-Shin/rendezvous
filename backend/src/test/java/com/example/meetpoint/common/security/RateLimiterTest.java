package com.example.meetpoint.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.meetpoint.common.exception.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    /** 시간을 손으로 옮길 수 있는 시계 */
    static final class MovableClock extends Clock {
        Instant now = Instant.parse("2026-12-03T00:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void recommendIsLimitedPerIpAndTellsHowLongToWait() {
        var clock = new MovableClock();
        var limiter = new RateLimiter(clock);
        for (int i = 0; i < 8; i++) {
            limiter.check(RateLimiter.Action.RECOMMEND, "1.1.1.1");
            clock.now = clock.now.plus(Duration.ofMinutes(1));
        }
        // 9번째: 첫 요청이 한 시간 창에서 빠질 때까지 52분
        assertThatThrownBy(() -> limiter.check(RateLimiter.Action.RECOMMEND, "1.1.1.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("한 시간에 8번")
                .hasMessageContaining("약 52분 뒤");
        // 다른 사람(IP)은 영향 없음
        limiter.check(RateLimiter.Action.RECOMMEND, "2.2.2.2");
        // 안내한 52분 뒤면 첫 요청이 한 시간 창에서 빠져 다시 된다
        clock.now = clock.now.plus(Duration.ofMinutes(52)).plusMillis(1);
        limiter.check(RateLimiter.Action.RECOMMEND, "1.1.1.1");
    }

    @Test
    void actionsAreCountedSeparately() {
        var limiter = new RateLimiter(new MovableClock());
        for (int i = 0; i < 8; i++) {
            limiter.check(RateLimiter.Action.RECOMMEND, "1.1.1.1");
        }
        limiter.check(RateLimiter.Action.SEARCH_LOCATION, "1.1.1.1");
        assertThat(RateLimiter.message(RateLimiter.Action.SEARCH_LOCATION, 300, 3)).isEqualTo("요청이 너무 잦아요. 약 3분 뒤 다시 시도해 주세요.");
    }

    @Test
    void recommendLimitCanBeRaisedForDevelopment() {
        var limiter = new RateLimiter(new MovableClock(), 20);
        for (int i = 0; i < 20; i++) {
            limiter.check(RateLimiter.Action.RECOMMEND, "127.0.0.1");
        }
        assertThatThrownBy(() -> limiter.check(RateLimiter.Action.RECOMMEND, "127.0.0.1"))
                .hasMessageContaining("한 시간에 20번");
    }

    @Test
    void aiLimitsKeepDefaultsAndCanBeRaisedForEvaluation() {
        var defaults = new RateLimiter(new MovableClock(), 8);
        for (int i = 0; i < 30; i++) {
            defaults.check(RateLimiter.Action.NL_CONDITIONS, "127.0.0.1");
        }
        assertThatThrownBy(() -> defaults.check(RateLimiter.Action.NL_CONDITIONS, "127.0.0.1"));
        var eval = new RateLimiter(new MovableClock(), 8, 100, 100);
        for (int i = 0; i < 100; i++) {
            eval.check(RateLimiter.Action.NL_CONDITIONS, "127.0.0.1");
            eval.check(RateLimiter.Action.INTERPRET_PURPOSE, "127.0.0.1");
        }
        assertThatThrownBy(() -> eval.check(RateLimiter.Action.INTERPRET_PURPOSE, "127.0.0.1"));
    }
}
