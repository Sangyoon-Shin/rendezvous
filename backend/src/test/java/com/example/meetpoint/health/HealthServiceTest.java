package com.example.meetpoint.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.health.ComponentStatus.Status;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HealthServiceTest {

    @Test
    void overallIsUpWhenAllComponentsUp() {
        assertThat(HealthService.overall(Map.of("database", new ComponentStatus(Status.UP, "")))).isEqualTo("UP");
    }

    @Test
    void overallIsDegradedWhenComponentNotConfigured() {
        assertThat(HealthService.overall(Map.of("database", new ComponentStatus(Status.NOT_CONFIGURED, ""))))
                .isEqualTo("DEGRADED");
    }

    @Test
    void overallIsDownWhenAnyComponentDown() {
        assertThat(HealthService.overall(Map.of(
                "database", new ComponentStatus(Status.DOWN, ""),
                "other", new ComponentStatus(Status.UP, "")))).isEqualTo("DOWN");
    }
}
