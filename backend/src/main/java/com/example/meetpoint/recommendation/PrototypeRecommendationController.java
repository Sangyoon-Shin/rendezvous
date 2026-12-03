package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.purpose.PurposeInterpreter;
import com.example.meetpoint.purpose.Subpurpose;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import jakarta.validation.Valid;
import com.example.meetpoint.common.kakao.KakaoQuota;
import java.util.Arrays;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 1단계 선택 가능성 프로토타입 API (동기, 명세서 21.2). 모임·공유 토큰이 없는 테스트용이며
 * 4단계에서 {@code POST /api/meetings/{shareToken}/recommendations} 로 옮긴다 (stage1-decisions D-17).
 */
@RestController
@RequestMapping("/api/prototype")
public class PrototypeRecommendationController {

    private final PrototypeRecommendationService service;
    private final RecommendationJobService jobs;
    private final KakaoQuota quota;
    private final PurposeInterpreter interpreter;
    private final RateLimiter rateLimiter;

    public PrototypeRecommendationController(PrototypeRecommendationService service, RecommendationJobService jobs,
                                             KakaoQuota quota, PurposeInterpreter interpreter, RateLimiter rateLimiter) {
        this.service = service;
        this.jobs = jobs;
        this.quota = quota;
        this.interpreter = interpreter;
        this.rateLimiter = rateLimiter;
    }

    /** 오늘 외부 API 사용량 (명세서 16.3). limit 은 무료 한도 × 쓸 비율 (기본 100%). 호출 수만 있고 외부 응답 내용은 없다. */
    @GetMapping("/quota")
    public List<KakaoQuota.Usage> quota() {
        return List.of(quota.usage(KakaoQuota.Api.ROUTE), quota.usage(KakaoQuota.Api.LOCAL));
    }

    public record StationOption(String id, String name, List<String> lines, double lat, double lng) {
    }

    public record PurposeOption(String code, String label) {
    }

    /** 출발역 선택 목록 (1단계 테스트 범위 역). */
    @GetMapping("/stations")
    public List<StationOption> stations() {
        return service.stations().stream().map(a -> new StationOption(a.id(), a.name(), a.lines(), a.lat(), a.lon())).toList();
    }

    /** 1단계에서 공개하는 세부 목적 (상권 기반 4개). */
    @GetMapping("/purposes")
    public List<PurposeOption> purposes() {
        return Arrays.stream(Subpurpose.values()).map(p -> new PurposeOption(p.name(), p.label())).toList();
    }

    /**
     * 직접 입력 목적 해석 요청 (D-40). 원문은 해석에만 쓰고 저장·로그에 남기지 않는다.
     *
     * @param selected 버튼으로 고른 목적 (해석하지 못하면 이것)
     */
    public record InterpretRequest(@NotBlank @Size(max = PurposeInterpreter.MAX_TEXT) String text, Subpurpose selected) {
    }

    /**
     * 해석 결과. 추천 요청에는 purpose 를 subpurposeCode 로, themeCode·keyword·source 를 customPurpose 로 보낸다.
     *
     * @param storeBasis 테마 가게 수를 순위에 반영하는지
     */
    public record InterpretView(String purpose, String purposeLabel, String themeCode, String themeLabel, String keyword,
                                String source, boolean storeBasis, String message) {

        static InterpretView of(PurposeInterpreter.Interpretation i) {
            return new InterpretView(i.purpose().name(), i.purpose().label(),
                    i.theme() == null ? null : i.theme().code(), i.theme() == null ? null : i.theme().label(),
                    i.keyword(), i.source().name(), i.theme() != null && i.theme().storeBasis(), i.message());
        }
    }

    /** 직접 입력한 모임 목적을 사전(→ 사전에 없으면 LLM)으로 해석한다. IP 당 시간당 60회. */
    @PostMapping("/purposes/interpret")
    public ResponseEntity<InterpretView> interpret(@Valid @RequestBody InterpretRequest request,
                                                   jakarta.servlet.http.HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.INTERPRET_PURPOSE, http.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(InterpretView.of(interpreter.interpret(request.text(), request.selected())));
    }

    @PostMapping("/recommendations/midpoint")
    public ResponseEntity<RecommendationResult> midpoint(@Valid @RequestBody PrototypeRecommendationRequest request,
                                                         jakarta.servlet.http.HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.RECOMMEND, http.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.recommendMidpoint(request));
    }

    /**
     * 비동기 추천 시작 (명세서 14장). 202 와 작업 id 를 돌려주고, 진행·결과는 GET 으로 1초 간격 조회한다.
     * method: PURPOSE_FIT(목적 맞춤, 기본) | MIDPOINT(지도상 중간 역 비교 버전)
     */
    @PostMapping("/recommendation-jobs")
    public ResponseEntity<RecommendationJobService.JobView> startJob(
            @Valid @RequestBody PrototypeRecommendationRequest request,
            @RequestParam(name = "method", defaultValue = "PURPOSE_FIT") RecommendationJobService.Method method,
            jakarta.servlet.http.HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.RECOMMEND, http.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore())
                .body(jobs.start(request, method));
    }

    @GetMapping("/recommendation-jobs/{jobId}")
    public ResponseEntity<RecommendationJobService.JobView> job(@PathVariable String jobId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.getPrototype(jobId));
    }

    @PostMapping("/recommendations")
    public ResponseEntity<RecommendationResult> recommend(@Valid @RequestBody PrototypeRecommendationRequest request,
                                                          jakarta.servlet.http.HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.RECOMMEND, http.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.recommend(request));
    }
}
