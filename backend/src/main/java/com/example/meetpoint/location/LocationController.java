package com.example.meetpoint.location;

import com.example.meetpoint.common.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
 * 출발지 검색 (명세서 18.1)과 추천 역 근처 장소 검색 (R-43). 검색어는 집 주소일 수 있으므로 요청 로그에 쿼리 문자열을
 * 남기지 않고(D-09), 응답은 캐시하지 않는다.
 */
@RestController
@RequestMapping("/api/locations")
@Validated
public class LocationController {

    private final LocationSearchService service;
    private final NearbyPlaceService nearby;
    private final PlacePhotoService photos;
    private final RateLimiter rateLimiter;

    public LocationController(LocationSearchService service, NearbyPlaceService nearby, PlacePhotoService photos,
                              RateLimiter rateLimiter) {
        this.service = service;
        this.nearby = nearby;
        this.photos = photos;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/search")
    public ResponseEntity<List<LocationSearchService.LocationOption>> search(
            @RequestParam("query") @Size(min = 1, max = 60) String query, HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.SEARCH_LOCATION, http.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.search(query));
    }

    /** 추천 역(areaId) 근처 반경 500m 안에서 검색어로 장소를 찾는다 (R-43). */
    @GetMapping("/nearby")
    public ResponseEntity<NearbyPlaceService.NearbyPlaces> nearby(
            @RequestParam("areaId") @Size(min = 1, max = 64) String areaId,
            @RequestParam("query") @Size(min = 1, max = NearbyPlaceService.MAX_QUERY_LENGTH) String query,
            @RequestParam(name = "page", defaultValue = "1") @Min(1) @Max(NearbyPlaceService.MAX_PAGE) int page,
            HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.SEARCH_NEARBY, http.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(nearby.search(areaId, query, page));
    }

    /**
     * 가게 사진 하나 (12-19 개편): 가게 이름 + 동네로 카카오 이미지 검색의 첫 미리보기 주소를 돌려준다.
     * 서버는 저장하지 않고, 같은 가게를 다시 부르지 않게 브라우저에만 하루 캐시한다.
     */
    @GetMapping("/place-photo")
    public ResponseEntity<PlacePhotoService.PlacePhoto> placePhoto(
            @RequestParam("name") @Size(min = 1, max = 60) String name,
            @RequestParam(value = "address", required = false) @Size(max = 120) String address,
            HttpServletRequest http) {
        rateLimiter.check(RateLimiter.Action.PLACE_PHOTO, http.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(1)).cachePrivate())
                .body(photos.find(name, address));
    }
}
