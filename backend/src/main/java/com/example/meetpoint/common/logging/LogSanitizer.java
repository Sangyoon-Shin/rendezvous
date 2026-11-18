package com.example.meetpoint.common.logging;

import java.util.regex.Pattern;

/**
 * 로그에 남기기 전에 경로에서 비밀값을 가린다.
 *
 * <p>명세서 v2.2 18.1 은 공유 토큰을 경로에 넣는다({@code /api/meetings/{shareToken}}).
 * 경로를 그대로 로그에 남기면 로그만으로 모임에 접근할 수 있으므로 토큰 자리를 {@code ***} 로 바꾼다.
 * 이후 경로에 다른 토큰이 생겨도 새지 않도록, 토큰처럼 보이는 긴 무작위 문자열 구간도 함께 가린다.
 */
public final class LogSanitizer {

    static final String MASK = "***";

    /** /api/meetings/{shareToken}(/...) 의 토큰 구간 */
    private static final Pattern MEETING_TOKEN = Pattern.compile("(/api/meetings/)[^/]+");

    /** 경로 구간 전체가 20자 이상의 영숫자·-·_ 로만 이뤄진 경우 (보안 난수 토큰 형태) */
    private static final Pattern LONG_TOKEN_SEGMENT = Pattern.compile("(?<=/)[A-Za-z0-9_-]{20,}(?=/|$)");

    private LogSanitizer() {
    }

    /**
     * 토큰은 API 경로에만 들어가므로 긴 문자열 규칙은 {@code /api/} 아래에만 적용한다.
     * (Swagger 정적 파일처럼 이름이 긴 정상 경로가 로그에서 가려지지 않게)
     */
    public static String maskPath(String path) {
        if (path == null) {
            return null;
        }
        String masked = MEETING_TOKEN.matcher(path).replaceAll("$1" + MASK);
        return masked.startsWith("/api/") ? LONG_TOKEN_SEGMENT.matcher(masked).replaceAll(MASK) : masked;
    }
}
