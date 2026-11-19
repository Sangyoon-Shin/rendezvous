package com.example.meetpoint.location;

import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 출발지 검색 (명세서 18.1). 검색어는 집 주소일 수 있으므로 요청 로그에 쿼리 문자열을 남기지 않고(D-09),
 * 응답은 캐시하지 않는다.
 */
@RestController
@RequestMapping("/api/locations")
@Validated
public class LocationController {

    private final LocationSearchService service;

    public LocationController(LocationSearchService service) {
        this.service = service;
    }

    @GetMapping("/search")
    public ResponseEntity<List<LocationSearchService.LocationOption>> search(
            @RequestParam("query") @Size(min = 1, max = 60) String query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.search(query));
    }
}
