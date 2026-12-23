package com.example.meetpoint.transit.graph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 수도권 버스 노선망 (D-110). 공공데이터로 미리 만든 값이며 불변이라 여러 요청이 함께 쓴다.
 * 경로 조회 한도가 찼을 때의 예상 시간에만 쓴다.
 */
public final class BusNetwork {

    public record Stop(String name, double lat, double lon) {
    }

    /**
     * @param waitMinutes  기다리는 시간 (배차 간격의 절반, 최대 5분)
     * @param stops        지나는 순서대로 정류장 번호
     * @param offsetTenths 첫 정류장부터 걸린 시간 (0.1분)
     */
    public record Route(String name, double waitMinutes, int[] stops, int[] offsetTenths) {
        public double minutesAt(int position) {
            return offsetTenths[position] / 10.0;
        }
    }

    /** 노선과 그 노선에서 몇 번째로 서는지. */
    public record Call(int route, int position) {
    }

    /** @param meters 직선거리 */
    public record Near(int stop, double meters) {
    }

    @FunctionalInterface
    public interface Distance {
        double meters(double lat1, double lon1, double lat2, double lon2);
    }

    public static final BusNetwork EMPTY = new BusNetwork(List.of(), List.of());

    /** 격자 한 칸 (도). 위도 약 1.1km, 경도 약 1.1km 라 1km 안의 정류장은 둘레 9칸에 있다. */
    private static final double CELL_LAT = 0.01;
    private static final double CELL_LON = 0.0125;
    public static final double MAX_NEAR_METERS = 1_000;

    private final List<Stop> stops;
    private final List<Route> routes;
    private final List<List<Call>> calls;
    private final Map<Long, List<Integer>> grid = new HashMap<>();

    public BusNetwork(List<Stop> stops, List<Route> routes) {
        this.stops = List.copyOf(stops);
        this.routes = List.copyOf(routes);
        this.calls = new ArrayList<>(stops.size());
        for (int i = 0; i < stops.size(); i++) {
            calls.add(new ArrayList<>(4));
            Stop s = stops.get(i);
            grid.computeIfAbsent(cell(row(s.lat()), column(s.lon())), k -> new ArrayList<>()).add(i);
        }
        for (int r = 0; r < routes.size(); r++) {
            int[] ids = routes.get(r).stops();
            if (ids.length != routes.get(r).offsetTenths().length) {
                throw new IllegalArgumentException("정류장과 시간 수가 다름: " + routes.get(r).name());
            }
            for (int p = 0; p < ids.length; p++) {
                calls.get(ids[p]).add(new Call(r, p));
            }
        }
    }

    public boolean isEmpty() {
        return routes.isEmpty();
    }

    public List<Stop> stops() {
        return stops;
    }

    public List<Route> routes() {
        return routes;
    }

    /** 그 정류장에 서는 노선들. */
    public List<Call> callsAt(int stop) {
        return calls.get(stop);
    }

    /** 한 지점에서 maxMeters(1km 이하) 안의 정류장. */
    public List<Near> near(double lat, double lon, double maxMeters, Distance distance) {
        if (maxMeters > MAX_NEAR_METERS) {
            throw new IllegalArgumentException("정류장은 1km 안에서만 찾는다: " + maxMeters);
        }
        List<Near> out = new ArrayList<>();
        for (long r = row(lat) - 1; r <= row(lat) + 1; r++) {
            for (long c = column(lon) - 1; c <= column(lon) + 1; c++) {
                for (int i : grid.getOrDefault(cell(r, c), List.of())) {
                    double m = distance.meters(lat, lon, stops.get(i).lat(), stops.get(i).lon());
                    if (m <= maxMeters) {
                        out.add(new Near(i, m));
                    }
                }
            }
        }
        return out;
    }

    private static long row(double lat) {
        return (long) Math.floor(lat / CELL_LAT);
    }

    private static long column(double lon) {
        return (long) Math.floor(lon / CELL_LON);
    }

    private static long cell(long row, long column) {
        return row * 1_000_000 + column;
    }
}
