package com.example.meetpoint.meeting;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.meeting.ConditionDtos.ApplyResult;
import com.example.meetpoint.meeting.ConditionDtos.Patch;
import com.example.meetpoint.meeting.ConditionDtos.Preview;
import com.example.meetpoint.meeting.ConditionDtos.PreviewRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * "더 하고 싶은 말" (W-7 1단계, specs/005-nl-conditions plan "API"). 본인 참여자만 미리보기 · 저장,
 * 방장만 제안 닫기. 권한은 MeetingService 의 본인 · 방장 판단(Actor)을 그대로 쓴다.
 */
@RestController
public class ConditionController {

    private final ConditionService conditions;
    private final MeetingService meetings;

    public ConditionController(ConditionService conditions, MeetingService meetings) {
        this.conditions = conditions;
        this.meetings = meetings;
    }

    @PostMapping("/api/participants/{id}/conditions/preview")
    public ResponseEntity<Preview> preview(@PathVariable long id, @Valid @RequestBody PreviewRequest req,
                                           @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                           HttpServletRequest http) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(conditions.preview(id, CurrentMember.actor(auth), req.text(), http.getRemoteAddr()));
    }

    @PostMapping("/api/participants/{id}/conditions/apply")
    public ResponseEntity<ApplyResult> apply(@PathVariable long id, @Valid @RequestBody Patch patch,
                                             @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                             HttpServletRequest http) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(conditions.apply(id, CurrentMember.actor(auth), patch, http.getRemoteAddr()));
    }

    @DeleteMapping("/api/meetings/{shareToken}/suggestions/{id}")
    public ResponseEntity<Void> dismiss(@PathVariable String shareToken, @PathVariable long id,
                                        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        meetings.dismissSuggestion(shareToken, CurrentMember.actor(auth), id);
        return ResponseEntity.noContent().build();
    }
}
