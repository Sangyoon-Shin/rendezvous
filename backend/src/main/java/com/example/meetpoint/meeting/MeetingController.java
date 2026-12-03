package com.example.meetpoint.meeting;

import com.example.meetpoint.meeting.MeetingDtos.CreateMeetingRequest;
import com.example.meetpoint.meeting.MeetingDtos.CreateMeetingResponse;
import com.example.meetpoint.meeting.MeetingDtos.JoinRequest;
import com.example.meetpoint.meeting.MeetingDtos.JoinResponse;
import com.example.meetpoint.meeting.MeetingDtos.MeetingView;
import com.example.meetpoint.meeting.MeetingDtos.ParticipantView;
import com.example.meetpoint.meeting.MeetingDtos.PickRequest;
import com.example.meetpoint.meeting.MeetingDtos.UpdateMeetingRequest;
import com.example.meetpoint.meeting.MeetingDtos.UpdateParticipantRequest;
import com.example.meetpoint.recommendation.RecommendationJobService;
import com.example.meetpoint.recommendation.RecommendationJobService.JobView;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 모임·참여자·모임 추천 API (명세서 18.1). 공유 토큰은 경로에, 주최자·참여자 토큰은 Authorization: Bearer 로 (15.1).
 * 응답은 모두 캐시하지 않는다 (참여자 정보·결과가 바뀜).
 */
@RestController
public class MeetingController {

    private final MeetingService service;

    public MeetingController(MeetingService service) {
        this.service = service;
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @PostMapping("/api/meetings")
    public ResponseEntity<CreateMeetingResponse> create(@Valid @RequestBody CreateMeetingRequest req,
                                                        HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.create(req, http.getRemoteAddr()));
    }

    @GetMapping("/api/meetings/{shareToken}")
    public ResponseEntity<MeetingView> get(@PathVariable String shareToken,
                                           @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ok(service.get(shareToken, auth));
    }

    @PatchMapping("/api/meetings/{shareToken}")
    public ResponseEntity<MeetingView> update(@PathVariable String shareToken,
                                              @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                              @Valid @RequestBody UpdateMeetingRequest req) {
        return ok(service.update(shareToken, auth, req));
    }

    @DeleteMapping("/api/meetings/{shareToken}")
    public ResponseEntity<Void> delete(@PathVariable String shareToken,
                                       @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        service.delete(shareToken, auth);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/meetings/{shareToken}/participants")
    public ResponseEntity<JoinResponse> join(@PathVariable String shareToken, @Valid @RequestBody JoinRequest req,
                                             HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.join(shareToken, req, http.getRemoteAddr()));
    }

    /** 주최자가 참여자를 직접 추가 (주최자 토큰, D-56). 그 사람의 토큰은 돌려주지 않는다. */
    @PostMapping("/api/meetings/{shareToken}/participants/by-host")
    public ResponseEntity<ParticipantView> addByHost(@PathVariable String shareToken,
                                                     @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                     @Valid @RequestBody JoinRequest req, HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.addByHost(shareToken, auth, req, http.getRemoteAddr()));
    }

    @PatchMapping("/api/participants/{id}")
    public ResponseEntity<ParticipantView> updateParticipant(
            @PathVariable long id, @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @Valid @RequestBody UpdateParticipantRequest req) {
        return ok(service.updateParticipant(id, auth, req));
    }

    @DeleteMapping("/api/participants/{id}")
    public ResponseEntity<Void> deleteParticipant(
            @PathVariable long id, @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        service.deleteParticipant(id, auth);
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------ 투표·확정 (D-54)

    /** 참여자 투표 (참여자 토큰). 가장 최근 추천의 결과 카드 후보만. 다시 보내면 바뀐다. */
    @PostMapping("/api/meetings/{shareToken}/vote")
    public ResponseEntity<MeetingView> vote(@PathVariable String shareToken,
                                            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                            @Valid @RequestBody PickRequest req) {
        return ok(service.vote(shareToken, auth, req));
    }

    @DeleteMapping("/api/meetings/{shareToken}/vote")
    public ResponseEntity<MeetingView> unvote(@PathVariable String shareToken,
                                              @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ok(service.unvote(shareToken, auth));
    }

    /** 주최자 확정 (주최자 토큰). 다시 보내면 바뀐다. */
    @PostMapping("/api/meetings/{shareToken}/confirmation")
    public ResponseEntity<MeetingView> confirm(@PathVariable String shareToken,
                                               @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                               @Valid @RequestBody PickRequest req) {
        return ok(service.confirm(shareToken, auth, req));
    }

    @DeleteMapping("/api/meetings/{shareToken}/confirmation")
    public ResponseEntity<MeetingView> unconfirm(@PathVariable String shareToken,
                                                 @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ok(service.unconfirm(shareToken, auth));
    }

    /** 주최자가 추천 실행 → 202. 실행 중이면 그 작업 (14.3). */
    @PostMapping("/api/meetings/{shareToken}/recommendations")
    public ResponseEntity<JobView> recommend(
            @PathVariable String shareToken,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam(name = "method", defaultValue = "PURPOSE_FIT") RecommendationJobService.Method method,
            @Valid @RequestBody(required = false) MeetingDtos.RecommendRequest body,
            HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore())
                .body(service.recommend(shareToken, auth, method,
                        body == null || body.excludeStationIds() == null ? List.of() : body.excludeStationIds(),
                        http.getRemoteAddr()));
    }

    /** 추천 상태·결과 (X-Share-Token 필수, 참여자 토큰이 있으면 본인 경로 상세 포함). */
    @GetMapping("/api/recommendations/{id}")
    public ResponseEntity<JobView> recommendation(
            @PathVariable String id, @RequestHeader(value = "X-Share-Token", required = false) String shareToken,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestHeader(value = "X-Host-Token", required = false) String hostToken) {
        return ok(service.recommendation(id, shareToken, auth, hostToken));
    }
}
