package com.example.meetpoint.health;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * GET /api/health 응답.
 *
 * @param status         전체 상태: UP(모든 구성 요소 정상) / DEGRADED(일부 미연결) / DOWN(연결 실패 있음)
 * @param service        서비스 이름
 * @param version        서비스 버전
 * @param activeProfiles 실행 중인 Spring 프로필
 * @param components     구성 요소별 상태 (database 등)
 * @param timestamp      응답 시각
 */
public record HealthResponse(
        String status,
        String service,
        String version,
        List<String> activeProfiles,
        Map<String, ComponentStatus> components,
        OffsetDateTime timestamp) {
}
