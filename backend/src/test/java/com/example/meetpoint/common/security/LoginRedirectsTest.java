package com.example.meetpoint.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 로그인 뒤 돌아갈 주소는 랑데부 내부 경로만 (001-member FR-024, 보안 표 "오픈 리다이렉트"). */
class LoginRedirectsTest {

    @Test
    void internalPathsAreKept() {
        assertThat(LoginRedirects.safe("/m/abc")).isEqualTo("/m/abc");
        assertThat(LoginRedirects.safe("/meetings/new?x=1")).isEqualTo("/meetings/new?x=1");
        assertThat(LoginRedirects.safe("/")).isEqualTo("/");
    }

    @Test
    void externalOrAmbiguousTargetsFallBackToRoot() {
        assertThat(LoginRedirects.safe("https://evil.com")).isEqualTo("/");
        assertThat(LoginRedirects.safe("//evil.com")).isEqualTo("/");
        assertThat(LoginRedirects.safe("/\\evil.com")).isEqualTo("/");
        assertThat(LoginRedirects.safe("/a\\b")).isEqualTo("/");
        assertThat(LoginRedirects.safe("/a\r\nLocation: x")).isEqualTo("/");
        assertThat(LoginRedirects.safe("evil.com")).isEqualTo("/");
        assertThat(LoginRedirects.safe(null)).isEqualTo("/");
        assertThat(LoginRedirects.safe("/" + "a".repeat(300))).isEqualTo("/");
    }
}
