package com.example.meetpoint.common.security;

import java.util.List;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

/**
 * 로그인 회원 id 읽기 (001-member). 세션의 인증 정보에는 회원 id 하나만 넣는다 —
 * 카카오 회원번호 · 닉네임 · 토큰은 들어가지 않는다 (FR-021).
 */
public final class CurrentMember {

    public static final String ATTRIBUTE = "memberId";

    private CurrentMember() {
    }

    /** 로그인 회원 id, 없으면 null. */
    public static Long id() {
        return idOf(SecurityContextHolder.getContext().getAuthentication());
    }

    /** 인증 정보에서 회원 id, 없으면 null. */
    public static Long idOf(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof OAuth2User user)) {
            return null;
        }
        Object id = user.getAttributes().get(ATTRIBUTE);
        return id instanceof Number n ? n.longValue() : null;
    }

    /** 요청 헤더의 Bearer 토큰과 로그인 회원으로 {@link Actor} 를 만든다. */
    public static Actor actor(String authorization) {
        return Actor.of(authorization, id());
    }

    /** 세션에 넣을 회원 principal: 속성은 회원 id 하나. */
    public static OAuth2User principal(long memberId) {
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_MEMBER")), Map.of(ATTRIBUTE, memberId),
                ATTRIBUTE);
    }
}
