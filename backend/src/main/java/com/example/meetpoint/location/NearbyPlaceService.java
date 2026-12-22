package com.example.meetpoint.location;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.kakao.KakaoQuota;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 추천 역 근처 장소 검색 (R-43). 카드의 "가볼 만한 곳"과 같은 기준점(역 또는 상권 중심)에서 반경 500m 안을
 * 카카오 키워드 검색으로 찾는다. 요청 시점에만 조회하고 저장·캐시·로그하지 않는다 (명세서 17.4, D-09).
 */
@Service
public class NearbyPlaceService {

    static final int RADIUS_METERS = 500;
    static final int MAX_QUERY_LENGTH = 30;
    /** 카카오 검색어 검색은 15곳씩 3쪽까지만 준다 */
    static final int MAX_PAGE = 3;

    /**
     * @param status OK(찾음) | NONE(근처에 없음) | UNAVAILABLE(오늘 검색 한도를 다 썼거나 카카오 오류)
     * @param page    이 결과의 쪽 (걸러서 빈 쪽은 건너뛴다)
     * @param hasMore 다시 찾기로 보여 줄 다음 쪽이 있는가
     */
    public record NearbyPlaces(String areaId, String areaName, String status, int radiusMeters,
                               List<NearbyPlace> places, int page, boolean hasMore) {
    }

    /**
     * @param phone 카카오에 등록된 전화번호 (없으면 null)
     * @param lat   지도 표시용 가게 좌표 (모르면 null). 가게 위치라 사람 위치가 아니며, 저장·로그하지 않는다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NearbyPlace(String placeId, String name, String category, String address, int walkMinutes,
                              String placeUrl, String phone, Double lat, Double lng) {
    }

    private final Supplier<StationData> stations;
    private final PlaceSearchClient places;
    private final BooleanSupplier quotaLeft;

    @Autowired
    public NearbyPlaceService(StationDataRepository repository, PlaceSearchClient places, KakaoQuota quota) {
        this(repository::get, places, () -> quota.usage(KakaoQuota.Api.LOCAL).remaining() > 0);
    }

    NearbyPlaceService(Supplier<StationData> stations, PlaceSearchClient places, BooleanSupplier quotaLeft) {
        this.stations = stations;
        this.places = places;
        this.quotaLeft = quotaLeft;
    }

    public NearbyPlaces search(String areaId, String rawQuery, int firstPage) {
        String query = rawQuery == null ? "" : rawQuery.strip();
        if (query.isEmpty() || query.length() > MAX_QUERY_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "검색어는 1~" + MAX_QUERY_LENGTH + "자로 입력해 주세요.");
        }
        StationData data = stations.get();
        StationArea area = areaId == null ? null : data.area(areaId);
        if (area == null || !data.inRegion(area)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "역을 찾을 수 없어요.");
        }
        int page = firstPage;
        PlaceSearchClient.PlacePage result = places.searchKeyword(query, area.destLat(), area.destLon(), RADIUS_METERS, page);
        while (result.places().isEmpty() && result.hasMore() && page < MAX_PAGE) {
            result = places.searchKeyword(query, area.destLat(), area.destLon(), RADIUS_METERS, ++page);
        }
        List<NearbyPlace> found = result.places().stream()
                .map(p -> new NearbyPlace(p.id(), p.name(), p.category(), p.address(), walkMinutes(p.distanceMeters()),
                        p.placeUrl(), p.phone(), p.lat(), p.lng()))
                .toList();
        String status = !found.isEmpty() ? "OK" : quotaLeft.getAsBoolean() ? "NONE" : "UNAVAILABLE";
        return new NearbyPlaces(area.id(), area.name(), status, RADIUS_METERS, found, page,
                result.hasMore() && page < MAX_PAGE);
    }

    /** 직선거리 × 1.3 을 분속 75m 로 (추천 카드와 같은 추정). */
    static int walkMinutes(double meters) {
        return (int) Math.max(1, Math.round(meters * 1.3 / 75));
    }
}
