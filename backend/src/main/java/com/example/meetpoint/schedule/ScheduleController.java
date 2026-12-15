package com.example.meetpoint.schedule;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.schedule.ScheduleDtos.ApplyResult;
import com.example.meetpoint.schedule.ScheduleDtos.AttendanceRequest;
import com.example.meetpoint.schedule.ScheduleDtos.AvailabilityRequest;
import com.example.meetpoint.schedule.ScheduleDtos.ConfirmTimeRequest;
import com.example.meetpoint.schedule.ScheduleDtos.ScheduleView;
import com.example.meetpoint.schedule.ScheduleDtos.UpdateScheduleRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 모임 시간 조율 API (specs/003-schedule contracts/api.md 2 ~ 6). 인증은 기존 모임 API 와 같다. */
@RestController
public class ScheduleController {

    private final ScheduleService service;

    public ScheduleController(ScheduleService service) {
        this.service = service;
    }

    @GetMapping("/api/meetings/{shareToken}/schedule")
    public ResponseEntity<ScheduleView> view(@PathVariable String shareToken,
                                             @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ok(service.view(shareToken, CurrentMember.actor(auth)));
    }

    @PutMapping("/api/meetings/{shareToken}/schedule")
    public ResponseEntity<ApplyResult> update(@PathVariable String shareToken,
                                              @Valid @RequestBody UpdateScheduleRequest req,
                                              @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                              HttpServletRequest http) {
        return ok(service.update(shareToken, CurrentMember.actor(auth), req, http.getRemoteAddr()));
    }

    @PutMapping("/api/participants/{id}/availability")
    public ResponseEntity<ScheduleView> availability(@PathVariable long id, @Valid @RequestBody AvailabilityRequest req,
                                                     @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                     HttpServletRequest http) {
        return ok(service.saveAvailability(id, CurrentMember.actor(auth), req, http.getRemoteAddr()));
    }

    @PostMapping("/api/meetings/{shareToken}/schedule/confirmation")
    public ResponseEntity<ApplyResult> confirm(@PathVariable String shareToken, @Valid @RequestBody ConfirmTimeRequest req,
                                               @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                               HttpServletRequest http) {
        return ok(service.confirmTime(shareToken, CurrentMember.actor(auth), req, http.getRemoteAddr()));
    }

    @DeleteMapping("/api/meetings/{shareToken}/schedule/confirmation")
    public ResponseEntity<ScheduleView> unconfirm(@PathVariable String shareToken,
                                                  @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                  HttpServletRequest http) {
        return ok(service.unconfirmTime(shareToken, CurrentMember.actor(auth), http.getRemoteAddr()));
    }

    @PutMapping("/api/participants/{id}/attendance")
    public ResponseEntity<ScheduleView> attendance(@PathVariable long id, @Valid @RequestBody AttendanceRequest req,
                                                   @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                   HttpServletRequest http) {
        return ok(service.saveAttendance(id, CurrentMember.actor(auth), req.answer(), http.getRemoteAddr()));
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
