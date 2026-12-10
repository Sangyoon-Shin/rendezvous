package com.example.meetpoint.common.security;

/**
 * 요청한 사람 (001-member research R5): 비회원 토큰(Authorization: Bearer)과 로그인 회원 id 를 함께 들고 다닌다.
 * 방장 · 본인 판단은 {@code MeetingService} 가 이 두 값으로 한다 (specs/001-member/data-model.md "권한 판단").
 *
 * @param bearer   Bearer 토큰 (없으면 null)
 * @param memberId 로그인 회원 id (없으면 null)
 */
public record Actor(String bearer, Long memberId) {

    public static final Actor NONE = new Actor(null, null);

    /** "Authorization: Bearer xxx" 헤더 값과 회원 id 로 만든다. */
    public static Actor of(String authorization, Long memberId) {
        return new Actor(Tokens.bearer(authorization), memberId);
    }

    public boolean isMember() {
        return memberId != null;
    }
}
