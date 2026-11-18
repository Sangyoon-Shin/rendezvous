package com.example.meetpoint.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogSanitizerTest {

    @Test
    void masksShareTokenInMeetingPath() {
        assertThat(LogSanitizer.maskPath("/api/meetings/abc123/participants"))
                .isEqualTo("/api/meetings/***/participants");
        assertThat(LogSanitizer.maskPath("/api/meetings/abc123")).isEqualTo("/api/meetings/***");
    }

    @Test
    void masksLongRandomSegmentsElsewhere() {
        assertThat(LogSanitizer.maskPath("/api/other/Zx9_Kd83-JsQ0pLmN2vB7tYw/detail"))
                .isEqualTo("/api/other/***/detail");
    }

    @Test
    void keepsOrdinaryPaths() {
        assertThat(LogSanitizer.maskPath("/api/health")).isEqualTo("/api/health");
        assertThat(LogSanitizer.maskPath("/api/participants/42")).isEqualTo("/api/participants/42");
        assertThat(LogSanitizer.maskPath("/api/meetings")).isEqualTo("/api/meetings");
        assertThat(LogSanitizer.maskPath(null)).isNull();
    }

    @Test
    void keepsLongNonApiPathsReadable() {
        assertThat(LogSanitizer.maskPath("/swagger-ui/swagger-ui-standalone-preset.js"))
                .isEqualTo("/swagger-ui/swagger-ui-standalone-preset.js");
        assertThat(LogSanitizer.maskPath("/webjars/swagger-ui-standalone-preset"))
                .isEqualTo("/webjars/swagger-ui-standalone-preset");
    }
}
