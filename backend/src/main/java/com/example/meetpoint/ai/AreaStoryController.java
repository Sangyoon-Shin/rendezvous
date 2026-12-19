package com.example.meetpoint.ai;

import com.example.meetpoint.common.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 추천 카드 "이 상권은" 소개글 · 테마 태그 (12-19). 상권이 없는 역이면 204. */
@RestController
@RequestMapping("/api/areas")
@Validated
public class AreaStoryController {

    private final AreaStoryWriter writer;
    private final RateLimiter rateLimiter;

    public AreaStoryController(AreaStoryWriter writer, RateLimiter rateLimiter) {
        this.writer = writer;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/{areaId}/story")
    public ResponseEntity<AreaStoryWriter.AreaStory> story(
            @PathVariable @Size(min = 1, max = 64) String areaId,
            @RequestParam(value = "purpose", required = false) @Size(max = 40) String purpose,
            HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.AREA_STORY, http.getRemoteAddr());
        return writer.write(areaId, purpose)
                .map(s -> ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(6)).cachePrivate()).body(s))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
