package com.example.meetpoint.location;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PlacePhotoServiceTest {

    @Test
    void area_keepsDistrictAndStreetOnly() {
        assertThat(PlacePhotoService.area("서울 종로구 종로 19")).isEqualTo("종로구 종로");
        assertThat(PlacePhotoService.area("서울 중구 을지로1길 38")).isEqualTo("중구 을지로1길");
    }

    @Test
    void area_blankIsEmpty() {
        assertThat(PlacePhotoService.area(null)).isEmpty();
        assertThat(PlacePhotoService.area("  ")).isEmpty();
    }
}
