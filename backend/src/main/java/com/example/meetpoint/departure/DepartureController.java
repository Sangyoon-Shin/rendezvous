package com.example.meetpoint.departure;

import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.departure.DepartureDtos.DeparturesView;
import com.example.meetpoint.departure.DepartureDtos.HomeByRequest;
import com.example.meetpoint.departure.DepartureDtos.HomeByView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 귀가 마감 · 출발 · 귀가 API (specs/006-departure-time contracts/api.md 1 · 2). 인증은 기존 모임 API 와 같다. */
@RestController
public class DepartureController {

    private final DepartureService service;

    public DepartureController(DepartureService service) {
        this.service = service;
    }

    @PutMapping("/api/participants/{id}/home-by")
    public ResponseEntity<HomeByView> homeBy(@PathVariable long id, @Valid @RequestBody HomeByRequest req,
                                             @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                             HttpServletRequest http) {
        return ok(service.saveHomeBy(id, CurrentMember.actor(auth), req.homeBy(), http.getRemoteAddr()));
    }

    @GetMapping("/api/meetings/{shareToken}/departures")
    public ResponseEntity<DeparturesView> departures(@PathVariable String shareToken,
                                                     @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                     HttpServletRequest http) {
        return ok(service.departures(shareToken, CurrentMember.actor(auth), http.getRemoteAddr()));
    }

    @GetMapping("/api/meetings/{shareToken}/confirmed-route")
    public ResponseEntity<DepartureDtos.ConfirmedRouteView> confirmedRoute(@PathVariable String shareToken,
                                                     @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                     HttpServletRequest http) {
        return ok(service.confirmedRoute(shareToken, CurrentMember.actor(auth), http.getRemoteAddr()));
    }

    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
