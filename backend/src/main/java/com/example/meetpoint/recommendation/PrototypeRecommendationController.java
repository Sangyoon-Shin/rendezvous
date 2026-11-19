package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import jakarta.validation.Valid;
import java.util.Arrays;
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

    public PrototypeRecommendationController(PrototypeRecommendationService service) {
        this.service = service;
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

    @PostMapping("/recommendations/midpoint")
    public ResponseEntity<RecommendationResult> midpoint(@Valid @RequestBody PrototypeRecommendationRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.recommendMidpoint(request));
    }

    @PostMapping("/recommendations")
    public ResponseEntity<RecommendationResult> recommend(@Valid @RequestBody PrototypeRecommendationRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.recommend(request));
    }
}
