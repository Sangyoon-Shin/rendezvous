package com.example.meetpoint.member;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.common.security.SecurityEvents;
import com.example.meetpoint.common.security.Tokens;
import com.example.meetpoint.member.MemberDtos.DevLoginRequest;
import com.example.meetpoint.member.MemberDtos.MeView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 개발 · 자동 테스트용 가짜 로그인 (001-member research R7, FR-009).
 * {@code app.auth.dev-login-enabled=true} 일 때만 빈으로 등록된다 — 기본 설정(배포)에서는 이 경로 자체가 없다(404).
 * 카카오 로그인과 같은 형태의 세션(회원 id 하나)을 만든다.
 */
@RestController
@ConditionalOnProperty(name = "app.auth.dev-login-enabled", havingValue = "true")
public class DevLoginController {

    private final MemberRepository members;
    private final MemberService service;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    public DevLoginController(MemberRepository members, MemberService service) {
        this.members = members;
        this.service = service;
    }

    @PostMapping("/api/auth/dev-login")
    public ResponseEntity<MeView> login(@Valid @RequestBody DevLoginRequest req, HttpServletRequest http,
                                        HttpServletResponse res) {
        String nickname = req.nickname().strip();
        long id = members.upsertByKakaoId("dev-" + Tokens.hash(nickname).substring(0, 24), nickname);
        if (http.getSession(false) != null) {
            http.changeSessionId();   // 로그인 전 세션 id 를 버린다 (세션 고정 방지, FR-023)
        }
        OAuth2User principal = CurrentMember.principal(id);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "dev"));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, http, res);
        SecurityEvents.record(SecurityEvents.Event.DEV_LOGIN, id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.me(id));
    }
}
