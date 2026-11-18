package com.example.meetpoint.health;

import com.example.meetpoint.common.config.AppProperties;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

/** 구성 요소 상태를 모아 전체 상태를 결정한다. */
@Service
public class HealthService {

    private final DatabaseStatusChecker databaseStatusChecker;
    private final AppProperties appProperties;
    private final Environment environment;
    private final String serviceName;

    public HealthService(DatabaseStatusChecker databaseStatusChecker, AppProperties appProperties,
                         Environment environment, @Value("${spring.application.name}") String serviceName) {
        this.databaseStatusChecker = databaseStatusChecker;
        this.appProperties = appProperties;
        this.environment = environment;
        this.serviceName = serviceName;
    }

    public HealthResponse check() {
        Map<String, ComponentStatus> components = new LinkedHashMap<>();
        components.put("database", databaseStatusChecker.check());
        String status = overall(components);
        if (!appProperties.health().exposeDetails()) {
            // 배포 환경: 상태만 공개하고 프로필·오류 코드 같은 내부 정보는 숨긴다
            Map<String, ComponentStatus> brief = new LinkedHashMap<>();
            components.forEach((name, c) -> brief.put(name, new ComponentStatus(c.status(), null)));
            return new HealthResponse(status, serviceName, appProperties.version(), List.of(), brief,
                    OffsetDateTime.now());
        }
        return new HealthResponse(status, serviceName, appProperties.version(),
                effectiveProfiles(), components, OffsetDateTime.now());
    }

    /** 명시적으로 활성화한 프로필이 없으면 기본 프로필(spring.profiles.default)을 보여준다. */
    private List<String> effectiveProfiles() {
        String[] active = environment.getActiveProfiles();
        return Arrays.asList(active.length > 0 ? active : environment.getDefaultProfiles());
    }

    static String overall(Map<String, ComponentStatus> components) {
        boolean anyDown = components.values().stream()
                .anyMatch(c -> c.status() == ComponentStatus.Status.DOWN);
        if (anyDown) {
            return "DOWN";
        }
        boolean anyNotConfigured = components.values().stream()
                .anyMatch(c -> c.status() == ComponentStatus.Status.NOT_CONFIGURED);
        return anyNotConfigured ? "DEGRADED" : "UP";
    }
}
