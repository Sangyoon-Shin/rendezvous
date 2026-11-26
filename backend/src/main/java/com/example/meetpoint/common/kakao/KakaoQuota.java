package com.example.meetpoint.common.kakao;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 카카오 API 일일 사용량과 한도 (명세서 16.3, D-29). 한도 = 무료 한도 × 쓸 비율 (기본 100%, D-44).
 *
 * <ul>
 *   <li>호출할 때마다 먼저 1회를 예약한다. 오늘 사용량이 한도에 닿았거나, 제공자가 오늘 한도 초과라고
 *       답한 적이 있으면 예약이 거절되고 호출하지 않는다. (유료 API 를 켜 두면 무료 한도를 넘는 순간 과금)</li>
 *   <li>날짜는 한국 시간 기준. DB 가 있으면 external_api_usage 에 원자적으로 더하고, 없으면 메모리에서 센다.</li>
 * </ul>
 */
@Component
public class KakaoQuota {

    private static final Logger log = LoggerFactory.getLogger(KakaoQuota.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String PROVIDER = "KAKAO";

    public enum Api { ROUTE, LOCAL }

    /** @param limit 오늘 쓸 수 있는 최대 호출 수 (무료 한도 × 쓸 비율) */
    public record Usage(Api api, LocalDate date, int calls, int limit, boolean quotaHit) {

        public int remaining() {
            return quotaHit ? 0 : Math.max(0, limit - calls);
        }
    }

    private final JdbcTemplate jdbc;
    private final KakaoProperties props;
    private final Clock clock;
    private final Map<String, AtomicInteger> memoryCalls = new ConcurrentHashMap<>();
    private final Map<String, Boolean> memoryHit = new ConcurrentHashMap<>();

    @Autowired
    public KakaoQuota(ObjectProvider<DataSource> dataSource, KakaoProperties props) {
        this(dataSource.getIfAvailable() == null ? null : new JdbcTemplate(dataSource.getIfAvailable()), props,
                Clock.system(KST));
    }

    /** @param jdbc null 이면 메모리에서만 센다 (테스트·DB 없는 실행) */
    public KakaoQuota(JdbcTemplate jdbc, KakaoProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
    }

    /** 오늘 쓸 수 있는 최대 호출 수 = min(무료 한도 × 쓸 비율, 추가 상한). */
    public int limit(Api api) {
        int free = api == Api.ROUTE ? props.routeDailyFree() : props.localDailyFree();
        int cap = api == Api.ROUTE ? props.routeDailyCap() : props.localDailyCap();
        int byFree = (int) Math.floor(free * props.dailyUsageRatio());
        return cap > 0 ? Math.min(byFree, cap) : byFree;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(KST));
    }

    /** n 회를 예약한다. 한도를 넘으면 아무것도 더하지 않고 false. */
    public boolean tryAcquire(Api api, int n) {
        LocalDate day = today();
        int limit = limit(api);
        if (jdbc == null) {
            String key = api + ":" + day;
            if (Boolean.TRUE.equals(memoryHit.get(key))) {
                return false;
            }
            AtomicInteger c = memoryCalls.computeIfAbsent(key, k -> new AtomicInteger());
            int now = c.addAndGet(n);
            if (now > limit) {
                c.addAndGet(-n);
                return false;
            }
            return true;
        }
        try {
            // 행이 없으면 만들고, 있으면 한도 안일 때만 더한다 (한 문장이라 동시 요청에도 넘지 않음)
            List<Integer> r = jdbc.queryForList("""
                    INSERT INTO external_api_usage (provider, api, usage_date, calls)
                    SELECT ?, ?, ?, ? WHERE ? <= ?
                    ON CONFLICT (provider, api, usage_date) DO UPDATE
                        SET calls = external_api_usage.calls + EXCLUDED.calls, updated_at = now()
                        WHERE NOT external_api_usage.quota_hit AND external_api_usage.calls + EXCLUDED.calls <= ?
                    RETURNING calls""", Integer.class, PROVIDER, api.name(), day, n, n, limit, limit);
            return !r.isEmpty();
        } catch (RuntimeException e) {
            // 기록 실패로 서비스를 멈추지 않는다. 대신 메모리로 센다
            log.warn("Quota DB update failed, counting in memory: {}", e.getMessage());
            return tryAcquireInMemory(api, n, day, limit);
        }
    }

    private boolean tryAcquireInMemory(Api api, int n, LocalDate day, int limit) {
        AtomicInteger c = memoryCalls.computeIfAbsent(api + ":" + day, k -> new AtomicInteger());
        if (c.addAndGet(n) > limit) {
            c.addAndGet(-n);
            return false;
        }
        return true;
    }

    /** 제공자가 한도 초과라고 답했다: 오늘은 더 부르지 않는다. */
    public void markExhausted(Api api) {
        LocalDate day = today();
        log.warn("Kakao {} quota reported exhausted for {}", api, day);
        memoryHit.put(api + ":" + day, true);
        if (jdbc != null) {
            try {
                jdbc.update("""
                        INSERT INTO external_api_usage (provider, api, usage_date, quota_hit) VALUES (?, ?, ?, TRUE)
                        ON CONFLICT (provider, api, usage_date) DO UPDATE SET quota_hit = TRUE, updated_at = now()""",
                        PROVIDER, api.name(), day);
            } catch (RuntimeException e) {
                log.warn("Quota exhausted flag not stored: {}", e.getMessage());
            }
        }
    }

    public Usage usage(Api api) {
        LocalDate day = today();
        int limit = limit(api);
        String key = api + ":" + day;
        if (jdbc != null) {
            try {
                List<Usage> rows = jdbc.query("""
                        SELECT calls, quota_hit FROM external_api_usage WHERE provider = ? AND api = ? AND usage_date = ?""",
                        (rs, i) -> new Usage(api, day, rs.getInt(1), limit,
                                rs.getBoolean(2) || Boolean.TRUE.equals(memoryHit.get(key))),
                        PROVIDER, api.name(), day);
                if (!rows.isEmpty()) {
                    return rows.get(0);
                }
            } catch (RuntimeException e) {
                log.warn("Quota DB read failed: {}", e.getMessage());
            }
        }
        AtomicInteger c = memoryCalls.get(key);
        return new Usage(api, day, c == null ? 0 : c.get(), limit, Boolean.TRUE.equals(memoryHit.get(key)));
    }

    /** 경로 API 인지 장소 API 인지 (요청 경로로 판단). */
    public static Api apiOf(String pathAndQuery) {
        return pathAndQuery.startsWith("/v2/routing") ? Api.ROUTE : Api.LOCAL;
    }
}
