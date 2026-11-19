package com.example.meetpoint.meeting;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 원본 좌표 보관 기간 배치 (명세서 15.2: 모임 생성 후 14일 [가설]이 지나면 삭제).
 * 서버가 켜질 때와 매시간 돈다. 지운 개수만 로그에 남긴다.
 */
@Component
public class LocationRetention {

    private static final Logger log = LoggerFactory.getLogger(LocationRetention.class);

    private final MeetingRepository repo;

    public LocationRetention(MeetingRepository repo) {
        this.repo = repo;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1H")
    public void purge() {
        try {
            int n = repo.purgeExpiredLocations(Instant.now());
            if (n > 0) {
                log.info("Deleted {} expired participant location(s)", n);
            }
        } catch (RuntimeException e) {
            log.warn("Location retention batch failed: {}", e.getMessage());
        }
    }
}
