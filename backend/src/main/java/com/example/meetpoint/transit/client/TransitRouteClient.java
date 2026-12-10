package com.example.meetpoint.transit.client;

import java.util.List;

/** 대중교통 실제 경로 조회 (명세서 12.2 어댑터). 1단계는 최단 경로(OPTIMAL)만 쓴다. */
public interface TransitRouteClient {

    RouteResult route(double fromLat, double fromLon, double toLat, double toLon);

    /**
     * 같은 출발·도착의 경로 후보 전부 (교통 선호로 고르기 위함, 명세서 4.4). 호출 1회.
     * 후보를 하나만 주는 제공자는 기본 구현대로 route() 결과 하나.
     */
    default List<RouteResult> routes(double fromLat, double fromLon, double toLat, double toLon) {
        return List.of(route(fromLat, fromLon, toLat, toLon));
    }

    enum Mode { BUS, SUBWAY, WALKING, BUS_AND_SUBWAY, UNKNOWN }

    record RoutePoint(double lat, double lng) {
    }

    record RouteLeg(Mode mode, Integer durationSeconds, List<RoutePoint> points,
                    List<String> lineNames, String boardingStop, String alightingStop) {
        public RouteLeg(Mode mode, Integer durationSeconds, List<RoutePoint> points) {
            this(mode, durationSeconds, points, List.of(), null, null);
        }

        public RouteLeg {
            points = List.copyOf(points);
            lineNames = lineNames == null ? List.of() : List.copyOf(lineNames);
        }
    }

    /**
     * @param minutes        총 소요 시간 (대기 포함, 분)
     * @param transfers      환승 수
     * @param walkingMinutes 응답에 있는 도보 시간 (카카오: 환승 도보만, 명세서 4.3)
     */
    record RouteResult(Status status, Integer minutes, Integer transfers, Integer walkingMinutes, String message,
                       List<RouteLeg> legs) {

        public RouteResult {
            legs = List.copyOf(legs);
        }

        public static RouteResult ok(int minutes, int transfers, int walkingMinutes) {
            return new RouteResult(Status.OK, minutes, transfers, walkingMinutes, null, List.of());
        }

        public static RouteResult fail(Status status, String message) {
            return new RouteResult(status, null, null, null, message, List.of());
        }

        public boolean ok() {
            return status == Status.OK;
        }
    }

    /** 명세서 14.1 의 실패 사유 코드. */
    enum Status {
        OK, ROUTE_NOT_FOUND, API_TIMEOUT, QUOTA_EXCEEDED, API_ERROR,
        /** 일시적 장애 (네트워크, HTTP 5xx). 작업 예산 안에서 한 번 다시 시도한다 (명세서 16.3). */
        API_UNAVAILABLE;

        public boolean retryable() {
            return this == API_TIMEOUT || this == API_UNAVAILABLE;
        }
    }
}
