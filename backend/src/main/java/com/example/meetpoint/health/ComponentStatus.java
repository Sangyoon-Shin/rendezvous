package com.example.meetpoint.health;

/**
 * 하위 구성 요소(DB 등)의 상태.
 *
 * @param status UP / DOWN / NOT_CONFIGURED
 * @param detail 사람이 읽을 수 있는 설명 (비밀값·접속 문자열은 포함하지 않음)
 */
public record ComponentStatus(Status status, String detail) {

    public enum Status {
        /** 연결되어 정상 동작 */
        UP,
        /** 설정되어 있으나 연결 실패 */
        DOWN,
        /** 현재 실행 모드에서 연결하지 않음 (nodb 프로필 등) */
        NOT_CONFIGURED
    }
}
