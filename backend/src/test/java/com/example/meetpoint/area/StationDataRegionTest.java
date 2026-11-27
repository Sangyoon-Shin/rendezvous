package com.example.meetpoint.area;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** D-55: 추천 범위를 시·도 여러 개로 (서울·경기·인천). */
class StationDataRegionTest {

    private static StationData data(String region) {
        return new StationData(null, Map.of(), region, "2026-09", "test");
    }

    private static StationArea area(String address) {
        return new StationArea("G1", "역", List.of(), 37.5, 127.0, address, Map.of());
    }

    @Test
    void regionListAcceptsEveryListedProvince() {
        StationData d = data("서울, 경기,인천");
        assertThat(d.regions()).containsExactly("서울", "경기", "인천");
        assertThat(d.regionLabel()).isEqualTo("서울·경기·인천");
        // 역 주소(역사정보 파일)는 앞부분으로
        assertThat(d.inRegion(area("서울특별시 강남구 강남대로 396"))).isTrue();
        assertThat(d.inRegion(area("경기도 수원시 팔달구 덕영대로 924"))).isTrue();
        assertThat(d.inRegion(area("인천광역시 부평구 광장로 16"))).isTrue();
        assertThat(d.inRegion(area("부산광역시 해운대구 해운대로 지하 626"))).isFalse();
        assertThat(d.inRegion(area(null))).isFalse();
        // 카카오 검색 주소는 줄임말("경기 성남시")도 있다
        assertThat(d.addressInRegion("경기 성남시 분당구 판교역로 160")).isTrue();
        assertThat(d.addressInRegion("부산 해운대구 우동")).isFalse();
    }

    @Test
    void singleRegionStillWorks() {
        StationData d = data("서울");
        assertThat(d.inRegion(area("서울시 마포구 양화로 160"))).isTrue();
        assertThat(d.inRegion(area("경기도 고양시"))).isFalse();
    }
}
