package com.example.meetpoint.area;

import java.util.List;
import java.util.Map;

/**
 * 1단계 후보 단위: 역(환승 묶음)과 상권 지표 (명세서 v2.5 1단계, stage1-decisions D-14).
 * 3단계에서 CandidateArea 로 옮긴다.
 *
 * <p>상권 중심 (D-36): 역에서 걸어갈 만한 거리 안에 역 중심보다 확실히 큰 음식점 밀집이 있으면 그 지점
 * ({@code areaLat/areaLon})이 도착점·가게 검색·후보 간격의 기준이다. 없으면 역 좌표. 출발지 쪽 접근 역 계산과
 * 출발지 검색·중간 역 비교는 계속 역 좌표({@code lat/lon})를 쓴다.
 *
 * @param metrics         지표 코드 → 원값 (station_area_metric, 상권 중심 기준). 계산할 수 없던 값은 null
 * @param areaLat         상권 중심 위도 (옮기지 않았으면 null)
 * @param areaWalkMinutes 역 → 상권 중심 도보 추정 (분, 옮기지 않았으면 null)
 */
public record StationArea(String id, String name, List<String> lines, double lat, double lon, String address,
                          Map<String, Double> metrics, Double areaLat, Double areaLon, Double areaWalkMinutes) {

    public StationArea(String id, String name, List<String> lines, double lat, double lon, String address,
                       Map<String, Double> metrics) {
        this(id, name, lines, lat, lon, address, metrics, null, null, null);
    }

    public Double metric(String code) {
        return metrics.get(code);
    }

    public boolean hasMetrics() {
        return !metrics.isEmpty();
    }

    /** 상권 중심을 역에서 옮겼는지 (D-36). */
    public boolean areaShifted() {
        return areaLat != null && areaLon != null;
    }

    /** 도착점(상권 중심) 위도. 옮기지 않았으면 역. */
    public double destLat() {
        return areaShifted() ? areaLat : lat;
    }

    public double destLon() {
        return areaShifted() ? areaLon : lon;
    }

    /** 역에서 내려 상권 중심까지 걷는 추정 시간 (분). 옮기지 않았으면 0. */
    public double arrivalWalkMinutes() {
        return areaShifted() && areaWalkMinutes != null ? areaWalkMinutes : 0;
    }

    /** 두 후보의 상권 중심 사이 거리 (후보 간격 판정, 명세서 10.8). */
    public double distanceMeters(StationArea other) {
        return distanceMeters(destLat(), destLon(), other.destLat(), other.destLon());
    }

    /** 두 지점의 거리(m). 수도권 범위(수십 km)용 평면 근사. */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double x = Math.toRadians(lon2 - lon1) * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        double y = Math.toRadians(lat2 - lat1);
        return Math.sqrt(x * x + y * y) * 6_371_000;
    }
}
