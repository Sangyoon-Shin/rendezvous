package com.example.meetpoint.common.security;

/**
 * 로그인 뒤 돌아갈 주소 검증 (001-member FR-024, 오픈 리다이렉트 방지).
 * 랑데부 안의 경로(/로 시작)만 허용하고, 다른 사이트로 해석될 수 있는 값은 "/" 로 바꾼다.
 */
public final class LoginRedirects {

    public static final String SESSION_KEY = "LOGIN_REDIRECT";
    private static final int MAX_LENGTH = 200;

    private LoginRedirects() {
    }

    /** 허용되는 내부 경로면 그대로, 아니면 "/". */
    public static String safe(String target) {
        if (target == null || target.isEmpty() || target.length() > MAX_LENGTH) {
            return "/";
        }
        // "/" 로 시작해야 하고, "//host" · "/\host" 처럼 브라우저가 다른 출처로 읽는 형태와 제어 문자는 막는다
        if (target.charAt(0) != '/' || target.startsWith("//") || target.startsWith("/\\")
                || target.indexOf('\\') >= 0 || target.chars().anyMatch(c -> c < 0x20 || c == 0x7f)) {
            return "/";
        }
        return target;
    }
}
