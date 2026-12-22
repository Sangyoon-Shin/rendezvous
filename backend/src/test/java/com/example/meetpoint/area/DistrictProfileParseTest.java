package com.example.meetpoint.area;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DistrictProfileParseTest {

    @Test
    void purposesFromJsonb() {
        assertThat(StationDataRepository.purposes("[\"술자리\", \"카페·대화\"]")).containsExactly("술자리", "카페·대화");
        assertThat(StationDataRepository.plain("카페·대화")).isEqualTo("카페, 대화");
        assertThat(StationDataRepository.purposes("[]")).isEmpty();
        assertThat(StationDataRepository.purposes(null)).isEmpty();
    }
}
