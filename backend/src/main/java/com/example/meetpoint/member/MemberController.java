package com.example.meetpoint.member;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.member.MemberDtos.MeView;
import com.example.meetpoint.member.MemberDtos.UpdateMeRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 정보 (specs/001-member/contracts/api.md 2절). 로그인 · 로그아웃은 SecurityConfig 가 처리한다.
 * {@code /api/me/**} 는 로그인 필요 (비로그인 401 LOGIN_REQUIRED).
 */
@RestController
@RequestMapping("/api/me")
public class MemberController {

    private final MemberService service;
    private final RateLimiter rateLimiter;

    public MemberController(MemberService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @GetMapping
    public ResponseEntity<MeView> me() {
        return ok(service.me(CurrentMember.id()));
    }

    @PatchMapping
    public ResponseEntity<MeView> update(@Valid @RequestBody UpdateMeRequest req, HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.MEMBER_WRITE, http.getRemoteAddr());
        return ok(service.updateNickname(CurrentMember.id(), req.nickname()));
    }
}
