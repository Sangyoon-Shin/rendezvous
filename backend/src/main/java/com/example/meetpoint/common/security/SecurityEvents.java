package com.example.meetpoint.common.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 보안 사건 기록 (001-member FR-028). 회원 id 만 남기고 카카오 회원번호 · 닉네임 · 토큰 · 좌표는 남기지 않는다.
 */
public final class SecurityEvents {

    public enum Event {
        LOGIN_SUCCESS, LOGIN_FAILURE, LOGIN_CANCELLED, LOGOUT, WITHDRAW, KAKAO_UNLINK_FAILED, DEV_LOGIN
    }

    private static final Logger log = LoggerFactory.getLogger("security");

    private SecurityEvents() {
    }

    public static void record(Event event, Long memberId) {
        log.info("security event={} member={}", event, memberId == null ? "-" : memberId);
    }

    /** 실패 원인은 OAuth 오류 코드(예: access_denied)처럼 짧은 식별자만 받는다. */
    public static void record(Event event, Long memberId, String reasonCode) {
        String reason = reasonCode == null ? "-" : reasonCode.replaceAll("[^A-Za-z0-9_.-]", "");
        reason = reason.isEmpty() ? "-" : reason.substring(0, Math.min(40, reason.length()));
        log.info("security event={} member={} reason={}", event, memberId == null ? "-" : memberId, reason);
    }
}
