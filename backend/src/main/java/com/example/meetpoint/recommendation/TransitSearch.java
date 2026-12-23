package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.transit.graph.BusNetwork;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * 한 출발지에서 버스와 지하철을 섞어 어디든 가장 빨리 가는 예상 경로 (D-110). 외부 호출이 없다.
 *
 * <p>탈것을 한 번 탈 때마다 한 바퀴씩, 최대 4번 탄다. 한 번 찾아 두면 도착지마다 {@link #to}로 꺼내 쓴다.
 * 출발 좌표를 담고 있으므로 요청 처리 중에만 쓰고 저장하지 않는다 (명세서 15.2).
 * 걷는 거리와 기다리는 시간은 모두 [가설]이며 카카오맵과 비교해 정했다 (stage1-decisions D-110).
 */
final class TransitSearch {

    static final int MAX_RIDES = 4;
    /** 출발지에서 정류장, 정류장에서 도착점까지 걷는 최대 시간 (분) */
    static final double STOP_WALK_MINUTES = 12;
    /** 버스에서 버스로 갈아탈 때 */
    static final double STOP_TO_STOP_MINUTES = 4;
    /** 정류장과 역 사이 */
    static final double STOP_TO_STATION_MINUTES = 7;

    enum Kind { ORIGIN, WALK, BUS, SUBWAY }

    /**
     * 여기까지 온 방법 (앞 단계로 거슬러 올라가면 전체 경로).
     *
     * @param at      도착 시각 (출발부터 분)
     * @param rides   지금까지 탄 횟수 (지하철 안에서 갈아탄 것 포함)
     * @param route   BUS: 노선 번호, from/to: 그 노선에서 타고 내리는 순번
     * @param station SUBWAY: 내리는 역, fromStation: 타는 역
     */
    record Step(double at, int rides, Step prev, Kind kind, int route, int from, int to, String fromStation,
                String station) {

        Step walk(double minutes) {
            return minutes <= 0 ? this : new Step(at + minutes, rides, this, Kind.WALK, -1, -1, -1, null, null);
        }

        double minutes() {
            return prev == null ? 0 : at - prev.at();
        }
    }

    /** @param minutes 도착점까지 (마지막 도보 포함), lastWalk: 내려서 도착점까지 걷는 시간 */
    record Arrival(double minutes, double lastWalk, List<Step> steps) {
        int transfers() {
            return Math.max(0, steps.get(steps.size() - 1).rides() - 1);
        }
    }

    private final BusNetwork bus;
    /** 몇 번째로 탄 것인지 → 정류장 · 역마다 막 내린 상태 */
    private final List<Step[]> offBus = new ArrayList<>();
    private final List<Map<String, Step>> offSubway = new ArrayList<>();

    private TransitSearch(BusNetwork bus) {
        this.bus = bus;
    }

    /** 버스 노선망이 없으면 null (지하철만으로 계산한다). */
    static TransitSearch from(StationData data, double lat, double lng) {
        if (data.bus() == null || data.bus().isEmpty()) {
            return null;
        }
        TransitSearch s = new TransitSearch(data.bus());
        s.run(data, lat, lng);
        return s;
    }

    private void run(StationData data, double lat, double lng) {
        int n = bus.stops().size();
        Step origin = new Step(0, 0, null, Kind.ORIGIN, -1, -1, -1, null, null);
        Step[] atStop = new Step[n];                       // 지금까지 가장 빠른 상태
        Map<String, Step> atStation = new HashMap<>();
        Step[] stopStarts = new Step[n];                   // 이번에 새로 탈 수 있는 곳
        for (BusNetwork.Near x : near(lat, lng, STOP_WALK_MINUTES)) {
            stopStarts[x.stop()] = atStop[x.stop()] = origin.walk(Origins.walkMinutes(x.meters()));
        }
        Map<String, Step> stationStarts = new HashMap<>();
        Map<String, List<BusNetwork.Near>> stopsOf = new HashMap<>();
        Map<Integer, List<Map.Entry<String, Double>>> stationsOf = new HashMap<>();
        for (StationArea a : data.all()) {
            double w = Origins.walkMinutes(StationArea.distanceMeters(lat, lng, a.lat(), a.lon()));
            if (w <= Origins.ACCESS_WALK_MINUTES) {
                stationStarts.put(a.id(), origin.walk(w));
            }
            List<BusNetwork.Near> stops = near(a.lat(), a.lon(), STOP_TO_STATION_MINUTES);
            stopsOf.put(a.id(), stops);
            stops.forEach(x -> stationsOf.computeIfAbsent(x.stop(), k -> new ArrayList<>())
                    .add(Map.entry(a.id(), Origins.walkMinutes(x.meters()))));
        }
        atStation.putAll(stationStarts);

        for (int ride = 0; ride < MAX_RIDES; ride++) {
            Step[] byBus = rideBuses(stopStarts, atStop);
            Map<String, Step> bySubway = rideSubway(data.graph(), stationStarts, atStation);
            offBus.add(byBus);
            offSubway.add(bySubway);
            if (ride == MAX_RIDES - 1) {
                break;
            }
            stopStarts = new Step[n];
            stationStarts = new HashMap<>();
            for (int i = 0; i < n; i++) {
                if (byBus[i] == null) {
                    continue;
                }
                stopStarts[i] = earlier(stopStarts[i], byBus[i]);   // 같은 정류장에서 갈아타기
                BusNetwork.Stop s = bus.stops().get(i);
                for (BusNetwork.Near x : near(s.lat(), s.lon(), STOP_TO_STOP_MINUTES)) {
                    walkTo(x.stop(), byBus[i], Origins.walkMinutes(x.meters()), atStop, stopStarts);
                }
                for (Map.Entry<String, Double> x : stationsOf.getOrDefault(i, List.of())) {
                    double at = byBus[i].at() + x.getValue();
                    if (atStation.get(x.getKey()) == null || at < atStation.get(x.getKey()).at()) {
                        Step step = byBus[i].walk(x.getValue());
                        atStation.put(x.getKey(), step);
                        stationStarts.put(x.getKey(), step);
                    }
                }
            }
            for (Map.Entry<String, Step> e : bySubway.entrySet()) {
                for (BusNetwork.Near x : stopsOf.getOrDefault(e.getKey(), List.of())) {
                    walkTo(x.stop(), e.getValue(), Origins.walkMinutes(x.meters()), atStop, stopStarts);
                }
            }
        }
    }

    private static void walkTo(int stop, Step from, double minutes, Step[] atStop, Step[] starts) {
        if (atStop[stop] == null || from.at() + minutes < atStop[stop].at()) {
            starts[stop] = atStop[stop] = from.walk(minutes);
        }
    }

    private static Step earlier(Step a, Step b) {
        return a == null || b.at() < a.at() ? b : a;
    }

    /** 새로 닿은 정류장을 지나는 노선을 한 번씩 훑는다: 가장 먼저 탈 수 있는 곳에서 타고, 더 빨라지는 곳마다 내린다. */
    private Step[] rideBuses(Step[] starts, Step[] atStop) {
        int[] firstBoarding = new int[bus.routes().size()];
        Arrays.fill(firstBoarding, Integer.MAX_VALUE);
        for (int i = 0; i < starts.length; i++) {
            if (starts[i] != null) {
                for (BusNetwork.Call c : bus.callsAt(i)) {
                    firstBoarding[c.route()] = Math.min(firstBoarding[c.route()], c.position());
                }
            }
        }
        Step[] off = new Step[starts.length];
        for (int r = 0; r < firstBoarding.length; r++) {
            if (firstBoarding[r] == Integer.MAX_VALUE) {
                continue;
            }
            BusNetwork.Route route = bus.routes().get(r);
            double departed = Double.POSITIVE_INFINITY;   // 첫 정류장을 떠난 셈으로 친 시각
            int boarded = -1;
            for (int p = firstBoarding[r]; p < route.stops().length; p++) {
                int stop = route.stops()[p];
                double at = departed + route.minutesAt(p);
                if (boarded >= 0 && (atStop[stop] == null || at < atStop[stop].at())
                        && (off[stop] == null || at < off[stop].at())) {
                    Step on = starts[route.stops()[boarded]];
                    off[stop] = new Step(at, on.rides() + 1, on, Kind.BUS, r, boarded, p, null, null);
                }
                if (starts[stop] != null) {
                    double d = starts[stop].at() + route.waitMinutes() - route.minutesAt(p);
                    if (d < departed) {
                        departed = d;
                        boarded = p;
                    }
                }
            }
        }
        for (int i = 0; i < off.length; i++) {
            if (off[i] != null) {
                atStop[i] = off[i];
            }
        }
        return off;
    }

    private static Map<String, Step> rideSubway(SubwayGraph graph, Map<String, Step> starts, Map<String, Step> atStation) {
        Map<String, Double> departures = new HashMap<>();
        starts.forEach((id, s) -> departures.put(id, s.at() + RecommendationRules.WAIT_MINUTES));
        Map<String, Step> off = new HashMap<>();
        graph.reachFrom(departures).forEach((id, a) -> {
            Step known = atStation.get(id);
            if (!id.equals(a.from()) && (known == null || a.minutes() < known.at())) {
                Step on = starts.get(a.from());
                off.put(id, new Step(a.minutes(), on.rides() + 1 + a.transfers(), on, Kind.SUBWAY, -1, -1, -1,
                        a.from(), id));
            }
        });
        atStation.putAll(off);
        return off;
    }

    private List<BusNetwork.Near> near(double lat, double lon, double walkMinutes) {
        return bus.near(lat, lon, walkMinutes * Origins.WALK_M_PER_MIN / Origins.WALK_FACTOR,
                StationArea::distanceMeters);
    }

    /**
     * 도착점(역 또는 상권 중심)까지 가장 빠른 방법. 닿지 못하면 null.
     *
     * @param maxTransfers 이 안에서 갈 수 있으면 그중 가장 빠른 것. 없거나 null 이면 전체에서 가장 빠른 것
     */
    Arrival to(StationArea dest, Integer maxTransfers) {
        List<BusNetwork.Near> stops = near(dest.destLat(), dest.destLon(), STOP_WALK_MINUTES);
        Step best = null;
        Step within = null;
        double bestWalk = 0;
        double withinWalk = 0;
        for (int ride = 0; ride < offBus.size(); ride++) {
            for (int i = -1; i < stops.size(); i++) {
                Step s = i < 0 ? offSubway.get(ride).get(dest.id()) : offBus.get(ride)[stops.get(i).stop()];
                if (s == null) {
                    continue;
                }
                double walk = i < 0 ? dest.arrivalWalkMinutes() : Origins.walkMinutes(stops.get(i).meters());
                if (best == null || s.at() + walk < best.at() + bestWalk) {
                    best = s;
                    bestWalk = walk;
                }
                if (maxTransfers != null && s.rides() - 1 <= maxTransfers
                        && (within == null || s.at() + walk < within.at() + withinWalk)) {
                    within = s;
                    withinWalk = walk;
                }
            }
        }
        if (best == null) {
            return null;
        }
        Step last = within != null ? within : best;
        double walk = within != null ? withinWalk : bestWalk;
        LinkedList<Step> steps = new LinkedList<>();
        for (Step s = last; s.kind() != Kind.ORIGIN; s = s.prev()) {
            steps.addFirst(s);
        }
        return new Arrival(last.at() + walk, walk, List.copyOf(steps));
    }
}
