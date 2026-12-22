package com.example.meetpoint.location;

import com.example.meetpoint.purpose.Subpurpose.Visit;
import java.util.List;

/** 실제 방문 후보 검색 (요청 시점 조회, 저장하지 않음 — 명세서 10.11, 17.4). */
public interface PlaceSearchClient {

    /** 반경 안의 장소. 실패하면 빈 목록 (호출자가 PLACE_NOT_FOUND 경고). */
    List<Place> search(Visit kind, double lat, double lon, int radiusMeters);

    /** 검색어로 반경 안의 장소 (직접 입력 목적, D-40). 업종을 거르지 않는다. 실패하면 빈 목록. */
    default List<Place> searchKeyword(String query, double lat, double lon, int radiusMeters) {
        return List.of();
    }

    /** 검색어 검색의 한 쪽 (1부터). 쪽 나누기를 모르는 구현은 첫 쪽만 있다. */
    default PlacePage searchKeyword(String query, double lat, double lon, int radiusMeters, int page) {
        return new PlacePage(page == 1 ? searchKeyword(query, lat, lon, radiusMeters) : List.of(), false);
    }

    /** @param hasMore 다음 쪽이 있는가 */
    record PlacePage(List<Place> places, boolean hasMore) {
    }

    /**
     * @param distanceMeters 검색 기준점(역)에서의 직선거리
     * @param phone          카카오에 등록된 전화번호 (없으면 null)
     * @param lat            장소 위도 (모르면 null). 지도 표시용으로 응답에만 쓰고 저장·로그하지 않는다
     * @param lng            장소 경도 (모르면 null)
     */
    record Place(String id, String name, String category, String detailCategory, String address,
                 double distanceMeters, String placeUrl, String phone, Double lat, Double lng) {

        public Place(String id, String name, String category, String detailCategory, String address,
                     double distanceMeters, String placeUrl) {
            this(id, name, category, detailCategory, address, distanceMeters, placeUrl, null, null, null);
        }
    }
}
