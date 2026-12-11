package com.example.meetpoint.common.exception;

import org.springframework.http.HttpStatus;

/**
 * API 오류 코드. 클라이언트는 HTTP 상태가 아니라 {@code code} 값으로 오류를 구분한다.
 * 도메인 오류 코드(예: 명세서 14.1 의 PLACE_NOT_FOUND, QUOTA_EXCEEDED)는 해당 기능 단계에서 추가한다.
 */
public enum ErrorCode {

    INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "요청 본문을 해석할 수 없습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증 정보가 없거나 올바르지 않습니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "이 작업을 수행할 권한이 없습니다."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 리소스를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."),
    CONFLICT(HttpStatus.CONFLICT, "현재 상태와 충돌하는 요청입니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다."),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "필요한 외부 자원에 연결할 수 없습니다."),
    /** 같은 IP 의 요청이 너무 잦음 (명세서 15.1) */
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 잦습니다."),
    /** 외부 API 일일 호출 한도에 닿아 새 작업을 받지 않음 (명세서 16.3) */
    QUOTA_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 사용할 수 있는 외부 조회 한도에 닿았습니다."),
    /** 회원 전용 동작을 로그인 없이 요청 (001-member). 화면은 이 코드로 로그인 안내를 띄운다 */
    LOGIN_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이 필요해요."),
    /** 확정 전 모임을 주최 중인데 탈퇴 (001-member US6) */
    HOSTING_ACTIVE_MEETINGS(HttpStatus.CONFLICT, "주최 중인 모임을 먼저 삭제하거나 확정해 주세요."),
    /** 내 장소 저장 개수 초과 (001-member FR-017) */
    SAVED_PLACE_LIMIT(HttpStatus.CONFLICT, "저장할 수 있는 장소 개수를 넘었어요."),
    /** 같은 모임에 이미 이 회원의 참여자가 있음 (001-member FR-013) */
    ALREADY_JOINED_AS_MEMBER(HttpStatus.CONFLICT, "이미 이 모임에 참여했어요.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
