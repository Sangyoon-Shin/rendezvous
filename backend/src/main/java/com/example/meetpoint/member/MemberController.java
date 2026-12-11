package com.example.meetpoint.member;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.member.MemberDtos.MeView;
import com.example.meetpoint.member.MemberDtos.MyMeetingView;
import com.example.meetpoint.member.MemberDtos.SavedPlaceRequest;
import com.example.meetpoint.member.MemberDtos.SavedPlaceView;
import com.example.meetpoint.member.MemberDtos.UpdateMeRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 정보 · 내 장소 · 내 모임 · 탈퇴 (specs/001-member/contracts/api.md 2 · 3 · 4절). 로그인 · 로그아웃은 SecurityConfig.
 * {@code /api/me/**} 는 로그인 필요 (비로그인 401 LOGIN_REQUIRED).
 */
@RestController
@RequestMapping("/api/me")
public class MemberController {

    private final MemberService service;
    private final SavedPlaceService places;
    private final RateLimiter rateLimiter;

    public MemberController(MemberService service, SavedPlaceService places, RateLimiter rateLimiter) {
        this.service = service;
        this.places = places;
        this.rateLimiter = rateLimiter;
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    private void limitWrite(HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.MEMBER_WRITE, http.getRemoteAddr());
    }

    // ------------------------------------------------------------ 내 정보

    @GetMapping
    public ResponseEntity<MeView> me() {
        return ok(service.me(CurrentMember.id()));
    }

    @PatchMapping
    public ResponseEntity<MeView> update(@Valid @RequestBody UpdateMeRequest req, HttpServletRequest http) {
        limitWrite(http);
        return ok(service.updateNickname(CurrentMember.id(), req.nickname()));
    }

    /** 탈퇴 (US6). 성공하면 세션도 끝낸다. */
    @DeleteMapping
    public ResponseEntity<Void> withdraw(HttpServletRequest http, HttpServletResponse res) {
        limitWrite(http);
        service.withdraw(CurrentMember.id());
        new SecurityContextLogoutHandler().logout(http, res, null);
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------ 내 장소 (US4)

    @GetMapping("/places")
    public ResponseEntity<List<SavedPlaceView>> places() {
        return ok(places.list(CurrentMember.id()));
    }

    @PostMapping("/places")
    public ResponseEntity<SavedPlaceView> addPlace(@Valid @RequestBody SavedPlaceRequest req, HttpServletRequest http) {
        limitWrite(http);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(places.add(CurrentMember.id(), req));
    }

    @PatchMapping("/places/{id}")
    public ResponseEntity<SavedPlaceView> updatePlace(@PathVariable long id, @Valid @RequestBody SavedPlaceRequest req,
                                                      HttpServletRequest http) {
        limitWrite(http);
        return ok(places.update(CurrentMember.id(), id, req));
    }

    @DeleteMapping("/places/{id}")
    public ResponseEntity<Void> deletePlace(@PathVariable long id, HttpServletRequest http) {
        limitWrite(http);
        places.delete(CurrentMember.id(), id);
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------ 내 모임 (US5)

    @GetMapping("/meetings")
    public ResponseEntity<List<MyMeetingView>> meetings() {
        return ok(service.myMeetings(CurrentMember.id()));
    }
}
