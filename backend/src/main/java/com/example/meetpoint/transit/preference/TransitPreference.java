package com.example.meetpoint.transit.preference;

/** 대중교통 선호 (명세서 4.2). 비우면 OPTIMAL. */
public enum TransitPreference {
    /** 최단 시간 */
    OPTIMAL("최적"),
    /** 지하철 탑승 비율 최대 */
    SUBWAY_FIRST("지하철 우선"),
    /** 버스 탑승 비율 최대 */
    BUS_FIRST("버스 우선"),
    /** 환승 횟수 최소 */
    MIN_TRANSFER("최소 환승");

    private final String label;

    TransitPreference(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
