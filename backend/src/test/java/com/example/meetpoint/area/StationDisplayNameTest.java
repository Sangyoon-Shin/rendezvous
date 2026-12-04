package com.example.meetpoint.area;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 화면 역 이름 규칙 (D-66): 구분용 꼬리와 "역"은 떼고, 공식 부역명은 둔다. */
class StationDisplayNameTest {

    @Test
    void dropsTechnicalTags() {
        assertThat(StationDataRepository.displayName("신촌(지하)")).isEqualTo("신촌");
        assertThat(StationDataRepository.displayName("왕십리(분당)")).isEqualTo("왕십리");
        assertThat(StationDataRepository.displayName("서울역(경의선)")).isEqualTo("서울역");
    }

    @Test
    void keepsOfficialSubtitlesAndDropsTrailingStation() {
        assertThat(StationDataRepository.displayName("잠실(송파구청)")).isEqualTo("잠실(송파구청)");
        assertThat(StationDataRepository.displayName("신촌역")).isEqualTo("신촌");
        assertThat(StationDataRepository.displayName("서울역")).isEqualTo("서울역");
        assertThat(StationDataRepository.displayName("강남")).isEqualTo("강남");
        assertThat(StationDataRepository.displayName(null)).isNull();
    }

    @Test
    void cleansDistrictNames() {
        assertThat(StationDataRepository.displayDistrictName("신촌(지하)역 일대")).isEqualTo("신촌역 일대");
        assertThat(StationDataRepository.displayDistrictName("종로3가역 일대")).isEqualTo("종로3가역 일대");
    }
}
