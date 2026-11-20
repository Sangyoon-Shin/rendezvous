package com.example.meetpoint.location;

import com.example.meetpoint.purpose.Subpurpose.Visit;
import java.util.List;

/** 실제 방문 후보 검색 (요청 시점 조회, 저장하지 않음 — 명세서 10.11, 17.4). */
public interface PlaceSearchClient {

    /** 반경 안의 장소. 실패하면 빈 목록 (호출자가 PLACE_NOT_FOUND 경고). */
    List<Place> search(Visit kind, double lat, double lon, int radiusMeters);

    /**
     * @param distanceMeters 검색 기준점(역)에서의 직선거리
     * @param phone          카카오 장소 전화번호 (없으면 null). 예약·영업시간을 직접 확인할 수 있게 그대로 넘긴다
     */
    record Place(String id, String name, String category, String detailCategory, String address,
                 double distanceMeters, String placeUrl, String phone) {

        public Place(String id, String name, String category, String detailCategory, String address,
                     double distanceMeters, String placeUrl) {
            this(id, name, category, detailCategory, address, distanceMeters, placeUrl, null);
        }
    }
}
