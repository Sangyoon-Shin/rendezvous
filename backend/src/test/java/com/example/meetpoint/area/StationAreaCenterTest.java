package com.example.meetpoint.area;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.recommendation.dto.RecommendationResult.ArrivalPoint;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** D-36: 상권 중심을 옮긴 후보는 그 지점이 도착점·간격 기준, 역 좌표는 그대로. */
class StationAreaCenterTest {

    private final StationArea inha = new StationArea("G0518", "인하대역", List.of("수인분당선"), 37.44819, 126.64983,
            "인천광역시 미추홀구", Map.of(), 37.4523, 126.6558, 12.0);
    private final StationArea plain = new StationArea("G0442", "연수역", List.of("수인분당선"), 37.41777, 126.67899,
            "인천광역시 연수구", Map.of());

    @Test
    void shiftedAreaUsesCenterAsDestination() {
        assertThat(inha.areaShifted()).isTrue();
        assertThat(inha.destLat()).isEqualTo(37.4523);
        assertThat(inha.lat()).isEqualTo(37.44819);   // 출발 쪽 접근 역 계산은 역 좌표
        assertThat(inha.arrivalWalkMinutes()).isEqualTo(12.0);
        var p = ArrivalPoint.of(inha);
        assertThat(p.kind()).isEqualTo("AREA");
        assertThat(p.estimated()).isTrue();
        assertThat(p.walkFromStationMinutes()).isEqualTo(12.0);
    }

    @Test
    void stationWithoutShiftArrivesAtStation() {
        assertThat(plain.areaShifted()).isFalse();
        assertThat(plain.arrivalWalkMinutes()).isZero();
        var p = ArrivalPoint.of(plain);
        assertThat(p.kind()).isEqualTo("STATION");
        assertThat(p.lat()).isEqualTo(37.41777);
        assertThat(p.walkFromStationMinutes()).isNull();
    }

    @Test
    void spacingUsesAreaCenters() {
        var sameCenter = new StationArea("X", "옆역", List.of(), 37.4560, 126.6600, "인천광역시", Map.of(),
                37.4523, 126.6558, 8.0);
        assertThat(inha.distanceMeters(sameCenter)).isLessThan(1);
    }
}
