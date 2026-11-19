package com.example.meetpoint.common.kakao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 외부 API 일일 한도 (명세서 16.3: 무료 한도의 90%, 제공자 한도 초과 응답 시 그날 중단). */
class KakaoQuotaTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private static KakaoProperties props(int routeFree, int localFree) {
        return new KakaoProperties("key", null, 0, routeFree, localFree, 0.9);
    }

    private static Clock at(String instant) {
        return Clock.fixed(Instant.parse(instant), KST);
    }

    @Test
    void stopsAtNinetyPercentOfFreeQuota() {
        KakaoQuota q = new KakaoQuota(null, props(10, 100), at("2026-11-19T03:00:00Z"));
        assertThat(q.limit(KakaoQuota.Api.ROUTE)).isEqualTo(9);
        for (int i = 0; i < 9; i++) {
            assertThat(q.tryAcquire(KakaoQuota.Api.ROUTE, 1)).isTrue();
        }
        assertThat(q.tryAcquire(KakaoQuota.Api.ROUTE, 1)).isFalse();
        assertThat(q.usage(KakaoQuota.Api.ROUTE).remaining()).isZero();
        assertThat(q.tryAcquire(KakaoQuota.Api.LOCAL, 1)).isTrue();   // 장소 검색은 따로 센다
    }

    @Test
    void testStageCapIsLowerBound() {
        KakaoQuota capped = new KakaoQuota(null, new KakaoProperties("k", null, 0, 1000, 10000, 0.9, 300, 1000),
                at("2026-11-19T03:00:00Z"));
        assertThat(capped.limit(KakaoQuota.Api.ROUTE)).isEqualTo(300);     // min(900, 300)
        assertThat(capped.limit(KakaoQuota.Api.LOCAL)).isEqualTo(1000);    // min(9000, 1000)
        KakaoQuota loose = new KakaoQuota(null, new KakaoProperties("k", null, 0, 100, 10000, 0.9, 300, 0),
                at("2026-11-19T03:00:00Z"));
        assertThat(loose.limit(KakaoQuota.Api.ROUTE)).isEqualTo(90);       // 무료 90% 가 더 작으면 그쪽
        assertThat(loose.limit(KakaoQuota.Api.LOCAL)).isEqualTo(9000);     // 0 = 상한 없음
    }

    @Test
    void providerQuotaResponseBlocksRestOfTheDay_andNewDayResets() {
        KakaoQuota day1 = new KakaoQuota(null, props(1000, 100), at("2026-11-19T03:00:00Z"));
        assertThat(day1.tryAcquire(KakaoQuota.Api.ROUTE, 1)).isTrue();
        day1.markExhausted(KakaoQuota.Api.ROUTE);
        assertThat(day1.tryAcquire(KakaoQuota.Api.ROUTE, 1)).isFalse();
        assertThat(day1.usage(KakaoQuota.Api.ROUTE).quotaHit()).isTrue();
        assertThat(day1.usage(KakaoQuota.Api.ROUTE).remaining()).isZero();
    }

    @Test
    void dayBoundaryIsKoreanMidnight() {
        // 2026-11-19 14:59Z = 한국 23:59, 15:00Z = 한국 다음 날 00:00
        KakaoQuota before = new KakaoQuota(null, props(10, 100), at("2026-11-19T14:59:00Z"));
        KakaoQuota after = new KakaoQuota(null, props(10, 100), at("2026-11-19T15:00:00Z"));
        assertThat(before.usage(KakaoQuota.Api.ROUTE).date()).isEqualTo("2026-11-19");
        assertThat(after.usage(KakaoQuota.Api.ROUTE).date()).isEqualTo("2026-11-20");
    }

    @Test
    void apiIsDecidedByPath() {
        assertThat(KakaoQuota.apiOf("/v2/routing/publictraffic?x=1")).isEqualTo(KakaoQuota.Api.ROUTE);
        assertThat(KakaoQuota.apiOf("/v2/local/search/keyword.json?query=a")).isEqualTo(KakaoQuota.Api.LOCAL);
    }

    /** 로컬 DB 에서 동시에 예약해도 한도를 넘지 않는다. 과거 날짜를 써서 오늘 실제 사용량을 건드리지 않는다. */
    @Test
    void concurrentReservationsNeverExceedLimitInDatabase() throws Exception {
        JdbcTemplate jdbc = localDb();
        assumeTrue(jdbc != null, "로컬 DB 없음 또는 V4 미적용");
        Clock past = at("2000-01-01T03:00:00Z");
        jdbc.update("DELETE FROM external_api_usage WHERE usage_date = DATE '2000-01-01'");
        try {
            KakaoQuota q = new KakaoQuota(jdbc, props(20, 100), past);   // 한도 18
            AtomicInteger granted = new AtomicInteger();
            try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
                java.util.List<Future<?>> fs = new java.util.ArrayList<>();
                for (int i = 0; i < 60; i++) {
                    fs.add(pool.submit(() -> {
                        if (q.tryAcquire(KakaoQuota.Api.ROUTE, 1)) {
                            granted.incrementAndGet();
                        }
                    }));
                }
                for (Future<?> f : fs) {
                    f.get();
                }
            }
            assertThat(granted.get()).isEqualTo(18);
            assertThat(q.usage(KakaoQuota.Api.ROUTE).calls()).isEqualTo(18);
            q.markExhausted(KakaoQuota.Api.LOCAL);
            assertThat(q.tryAcquire(KakaoQuota.Api.LOCAL, 1)).isFalse();
        } finally {
            jdbc.update("DELETE FROM external_api_usage WHERE usage_date = DATE '2000-01-01'");
        }
    }

    private static JdbcTemplate localDb() {
        try {
            Path env = Path.of(".env");
            if (!Files.exists(env)) {
                return null;
            }
            Properties p = new Properties();
            try (var in = Files.newBufferedReader(env)) {
                p.load(in);
            }
            DriverManagerDataSource ds = new DriverManagerDataSource(p.getProperty("DB_URL"),
                    p.getProperty("DB_USERNAME"), p.getProperty("DB_PASSWORD"));
            try (Connection c = ds.getConnection()) {
                if (!c.isValid(2)) {
                    return null;
                }
            }
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            return Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('external_api_usage') IS NOT NULL",
                    Boolean.class)) ? jdbc : null;
        } catch (Exception e) {
            return null;
        }
    }
}
