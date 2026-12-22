package com.example.meetpoint.area;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 수도권 범위 판정 (D-34): 역 주소와 카카오 주소 모두 시·도 앞부분으로 본다. */
class StationDataRegionTest {

    private final StationData data = new StationData(null, Map.of(), " 서울, 경기 ,인천 ", "2026-09", "test");

    @Test
    void parsesRegionList() {
        assertThat(data.regions()).containsExactly("서울", "경기", "인천");
        assertThat(data.regionLabel()).isEqualTo("서울, 경기, 인천");
    }

    @Test
    void stationAndKakaoAddressesInCapitalArea() {
        assertThat(data.inRegionAddress("서울특별시 강남구 강남대로 396")).isTrue();
        assertThat(data.inRegionAddress("경기도 구리시 수택동 870-3")).isTrue();
        assertThat(data.inRegionAddress("인천광역시 부평구 광장로 16")).isTrue();
        assertThat(data.inRegionAddress("경기 성남시 분당구 판교역로 166")).isTrue();
        assertThat(data.inRegionAddress("인천 연수구 송도동")).isTrue();
    }

    @Test
    void outsideCapitalAreaRejected() {
        assertThat(data.inRegionAddress("부산 연제구 거제동 아시아드경기장")).isFalse();
        assertThat(data.inRegionAddress("충남 천안시 동남구")).isFalse();
        assertThat(data.inRegionAddress("")).isFalse();
        assertThat(data.inRegionAddress(null)).isFalse();
    }

    @Test
    void singleRegionStillWorks() {
        var seoul = new StationData(null, Map.of(), "서울", null, null);
        var area = new StationArea("G1", "부평", List.of(), 37.49, 126.72, "인천광역시 부평구", Map.of());
        assertThat(seoul.inRegion(area)).isFalse();
        assertThat(seoul.inRegionAddress("서울 중구")).isTrue();
    }
}
