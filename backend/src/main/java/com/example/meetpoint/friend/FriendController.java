package com.example.meetpoint.friend;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.friend.FriendDtos.CodeRequest;
import com.example.meetpoint.friend.FriendDtos.FavoriteRequest;
import com.example.meetpoint.friend.FriendDtos.FriendsView;
import com.example.meetpoint.friend.FriendDtos.GroupRequest;
import com.example.meetpoint.friend.FriendDtos.GroupView;
import com.example.meetpoint.friend.FriendDtos.GroupsRequest;
import com.example.meetpoint.friend.FriendDtos.InviteRequest;
import com.example.meetpoint.friend.FriendDtos.InviteResult;
import com.example.meetpoint.friend.FriendDtos.MembersRequest;
import com.example.meetpoint.friend.FriendDtos.PersonView;
import com.example.meetpoint.friend.FriendDtos.SharedMeeting;
import com.example.meetpoint.friend.FriendDtos.RequestResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * 친구 · 그룹 · 초대 (W-4, specs/002-friends plan "API"). {@code /api/me/**} 는 로그인 필요(SecurityConfig).
 * 쓰기는 IP 당 {@code FRIEND_WRITE} 제한 — 친구 코드 무작위 대입도 함께 막는다.
 */
@RestController
public class FriendController {

    private final FriendService service;
    private final RateLimiter rateLimiter;

    public FriendController(FriendService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    private void limit(HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.FRIEND_WRITE, http.getRemoteAddr());
    }

    @GetMapping("/api/me/friends")
    public ResponseEntity<FriendsView> view() {
        return ok(service.view(CurrentMember.id()));
    }

    /** 그 친구와 함께한 확정 모임 (나만 봄). */
    @GetMapping("/api/me/friends/{code}/meetings")
    public ResponseEntity<List<SharedMeeting>> sharedMeetings(@PathVariable String code) {
        return ok(service.sharedMeetings(CurrentMember.id(), code));
    }

    @PostMapping("/api/me/friends/requests")
    public ResponseEntity<RequestResult> request(@Valid @RequestBody CodeRequest req, HttpServletRequest http) {
        limit(http);
        return ok(service.request(CurrentMember.id(), req.code()));
    }

    @PostMapping("/api/me/friends/requests/{code}/accept")
    public ResponseEntity<PersonView> accept(@PathVariable String code, HttpServletRequest http) {
        limit(http);
        return ok(service.accept(CurrentMember.id(), code));
    }

    @DeleteMapping("/api/me/friends/requests/{code}")
    public ResponseEntity<Void> dropRequest(@PathVariable String code, HttpServletRequest http) {
        limit(http);
        service.dropRequest(CurrentMember.id(), code);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/me/friends/{code}")
    public ResponseEntity<Void> unfriend(@PathVariable String code, HttpServletRequest http) {
        limit(http);
        service.unfriend(CurrentMember.id(), code);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/api/me/friends/{code}/favorite")
    public ResponseEntity<Void> favorite(@PathVariable String code, @Valid @RequestBody FavoriteRequest req, HttpServletRequest http) {
        limit(http);
        service.favorite(CurrentMember.id(), code, req.favorite());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/api/me/friends/{code}/groups")
    public ResponseEntity<Void> setGroups(@PathVariable String code, @Valid @RequestBody GroupsRequest req,
                                          HttpServletRequest http) {
        limit(http);
        service.setGroups(CurrentMember.id(), code, req.groupIds());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/me/friends/groups")
    public ResponseEntity<GroupView> addGroup(@Valid @RequestBody GroupRequest req, HttpServletRequest http) {
        limit(http);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.addGroup(CurrentMember.id(), req.name()));
    }

    @PatchMapping("/api/me/friends/groups/{id}")
    public ResponseEntity<Void> renameGroup(@PathVariable long id, @Valid @RequestBody GroupRequest req,
                                            HttpServletRequest http) {
        limit(http);
        service.renameGroup(CurrentMember.id(), id, req.name());
        return ResponseEntity.noContent().build();
    }

    /** 그룹에 든 친구를 통째로 정한다 (그룹 설정 창). */
    @PutMapping("/api/me/friends/groups/{id}/members")
    public ResponseEntity<Void> setMembers(@PathVariable long id, @Valid @RequestBody MembersRequest req, HttpServletRequest http) {
        limit(http);
        service.setMembers(CurrentMember.id(), id, req.codes());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/me/friends/groups/{id}")
    public ResponseEntity<Void> deleteGroup(@PathVariable long id, HttpServletRequest http) {
        limit(http);
        service.deleteGroup(CurrentMember.id(), id);
        return ResponseEntity.noContent().build();
    }

    /** 방장이 친구를 모임에 초대 (US4). 방장 판단은 모임의 다른 방장 API 와 같다(로그인 회원 또는 주최자 토큰). */
    @PostMapping("/api/meetings/{shareToken}/invites")
    public ResponseEntity<InviteResult> invite(@PathVariable String shareToken, @Valid @RequestBody InviteRequest req,
                                               @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                               HttpServletRequest http) {
        limit(http);
        return ok(service.invite(shareToken, CurrentMember.actor(auth), req.codes()));
    }
}
