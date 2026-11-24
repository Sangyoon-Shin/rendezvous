package com.example.meetpoint.area;

import java.util.List;
import java.util.Map;

/**
 * 1단계 후보 단위: 역(환승 묶음)과 역 반경 상권 지표 (명세서 v2.5 1단계, stage1-decisions D-14).
 * 3단계에서 CandidateArea 로 옮긴다.
 *
 * @param metrics 지표 코드 → 원값 (station_area_metric). 계산할 수 없던 값은 null
 */
public record StationArea(String id, String name, List<String> lines, double lat, double lon, String address,
                          Map<String, Double> metrics) {

    public Double metric(String code) {
        return metrics.get(code);
    }

    public boolean hasMetrics() {
        return !metrics.isEmpty();
    }

    public double distanceMeters(StationArea other) {
        return distanceMeters(lat, lon, other.lat, other.lon);
    }

    /** 두 지점의 거리(m). 수도권 범위(수십 km)용 평면 근사. */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double x = Math.toRadians(lon2 - lon1) * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        double y = Math.toRadians(lat2 - lat1);
        return Math.sqrt(x * x + y * y) * 6_371_000;
    }
}
