package com.example.meetpoint.transit.graph;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 지하철 그래프 (노선별 역 노드 + RIDE/TRANSFER 간선). 불변이며 여러 요청이 함께 쓴다.
 * 간선 시간은 열차 탑승·환승 시간만이다(대기 없음). 후보 축소용 추정(명세서 8.3)과 추정 경로 선({@code GraphRoutes})에 쓴다.
 */
public final class SubwayGraph {

    /** 노선별 역. lat/lon 은 그 노선 승강장 쪽 좌표 (환승역은 노선마다 수백 m 떨어져 있다), 모르면 null */
    public record Hub(String id, String lineCode, String lineName, String name, String groupId, Double lat, Double lon) {
        public Hub(String id, String lineCode, String lineName, String name, String groupId) {
            this(id, lineCode, lineName, name, groupId, null, null);
        }
    }

    public record EdgeRow(String from, String to, double minutes, boolean transfer) {
    }

    private record Edge(int to, double minutes, boolean transfer) {
    }

    /** 역 묶음까지의 추정 시간(탑승·환승만)과 그 경로의 환승 수. */
    public record Reach(double minutes, int transfers) {
    }

    private final List<Hub> hubs;
    private final Map<String, Integer> index = new HashMap<>();
    private final List<List<Edge>> adjacency;
    private final Map<String, List<Integer>> groupHubs = new HashMap<>();
    private final String version;

    public SubwayGraph(List<Hub> hubs, List<EdgeRow> edges, String version) {
        this.hubs = List.copyOf(hubs);
        this.version = version;
        this.adjacency = new ArrayList<>(hubs.size());
        for (int i = 0; i < hubs.size(); i++) {
            Hub h = hubs.get(i);
            index.put(h.id(), i);
            adjacency.add(new ArrayList<>());
            groupHubs.computeIfAbsent(h.groupId(), k -> new ArrayList<>()).add(i);
        }
        for (EdgeRow e : edges) {
            Integer from = index.get(e.from());
            Integer to = index.get(e.to());
            if (from == null || to == null) {
                throw new IllegalArgumentException("간선의 역이 그래프에 없음: " + e.from() + " → " + e.to());
            }
            adjacency.get(from).add(new Edge(to, e.minutes(), e.transfer()));
        }
    }

    public String version() {
        return version;
    }

    public boolean hasGroup(String groupId) {
        return groupHubs.containsKey(groupId);
    }

    /** 한 노선으로 이어 타는 구간. stops = 지나는 역 (타는 역부터 내리는 역까지) */
    public record Ride(String lineName, double minutes, List<Hub> stops) {
        public List<String> groupIds() {
            return stops.stream().map(Hub::groupId).toList();
        }
    }

    /** 두 역 묶음 사이의 가장 빠른 경로 (탑승·환승 시간만, 대기 없음). */
    public record Path(double minutes, int transfers, List<Ride> rides) {
    }

    private record Search(double[] dist, int[] transfers, int[] prev, String[] origin) {
    }

    /** 여러 역에서 저마다 다른 시각에 출발했을 때 가장 빠른 도착. from = 그 경로가 출발한 역 묶음 */
    public record Arrival(double minutes, int transfers, String from) {
    }

    private Search search(String originGroupId) {
        return search(Map.of(originGroupId, 0.0));
    }

    /**
     * 출발 역 묶음의 모든 노선 노드에서 동시에 출발하는 다익스트라 (명세서 8.3 다중 출발점).
     * 같은 시간이면 환승이 적은 경로를 남긴다.
     *
     * @param starts 역 묶음 id → 그 역에서 출발하는 시각 (분)
     */
    private Search search(Map<String, Double> starts) {
        int n = hubs.size();
        double[] dist = new double[n];
        int[] transfers = new int[n];
        int[] prev = new int[n];
        String[] origin = new String[n];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        Arrays.fill(prev, -1);
        PriorityQueue<double[]> pq = new PriorityQueue<>((a, b) -> a[0] != b[0]
                ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        starts.forEach((group, at) -> {
            for (int s : groupHubs.getOrDefault(group, List.of())) {
                dist[s] = at;
                origin[s] = group;
                pq.add(new double[] {at, 0, s});
            }
        });
        while (!pq.isEmpty()) {
            double[] cur = pq.poll();
            int u = (int) cur[2];
            if (cur[0] > dist[u] + 1e-9 || (Math.abs(cur[0] - dist[u]) <= 1e-9 && cur[1] > transfers[u])) {
                continue;
            }
            for (Edge e : adjacency.get(u)) {
                double nd = dist[u] + e.minutes();
                int nt = transfers[u] + (e.transfer() ? 1 : 0);
                if (nd < dist[e.to()] - 1e-9 || (Math.abs(nd - dist[e.to()]) <= 1e-9 && nt < transfers[e.to()])) {
                    dist[e.to()] = nd;
                    transfers[e.to()] = nt;
                    prev[e.to()] = u;
                    origin[e.to()] = origin[u];
                    pq.add(new double[] {nd, nt, e.to()});
                }
            }
        }
        return new Search(dist, transfers, prev, origin);
    }

    /** 지나는 역까지 담은 경로 (지도에 선을 그릴 때). 이어지지 않으면 null. */
    public Path path(String originGroupId, String destinationGroupId) {
        Search s = search(originGroupId);
        int end = -1;
        for (int i : groupHubs.getOrDefault(destinationGroupId, List.of())) {
            if (!Double.isInfinite(s.dist()[i]) && (end < 0 || s.dist()[i] < s.dist()[end] - 1e-9
                    || (Math.abs(s.dist()[i] - s.dist()[end]) <= 1e-9 && s.transfers()[i] < s.transfers()[end]))) {
                end = i;
            }
        }
        if (end < 0) {
            return null;
        }
        List<Integer> nodes = new ArrayList<>();
        for (int i = end; i >= 0; i = s.prev()[i]) {
            nodes.add(0, i);
        }
        List<Ride> rides = new ArrayList<>();
        for (int k = 1; k < nodes.size(); k++) {
            Hub from = hubs.get(nodes.get(k - 1));
            Hub to = hubs.get(nodes.get(k));
            if (from.groupId().equals(to.groupId()) || !from.lineName().equals(to.lineName())) {
                continue;   // 환승
            }
            double minutes = s.dist()[nodes.get(k)] - s.dist()[nodes.get(k - 1)];
            Ride last = rides.isEmpty() ? null : rides.get(rides.size() - 1);
            if (last != null && last.lineName().equals(from.lineName())
                    && last.stops().get(last.stops().size() - 1).groupId().equals(from.groupId())) {
                List<Hub> stops = new ArrayList<>(last.stops());
                stops.add(to);
                rides.set(rides.size() - 1, new Ride(last.lineName(), last.minutes() + minutes, stops));
            } else {
                rides.add(new Ride(from.lineName(), minutes, List.of(from, to)));
            }
        }
        return new Path(s.dist()[end], s.transfers()[end], rides);
    }

    /** 반환: 역 묶음 id → 가장 빠른 노드의 시간. */
    public Map<String, Reach> reachFrom(String originGroupId) {
        Map<String, Reach> out = new HashMap<>();
        reachFrom(Map.of(originGroupId, 0.0)).forEach((g, a) -> out.put(g, new Reach(a.minutes(), a.transfers())));
        return out;
    }

    /** 여러 역에서 저마다의 시각(분)에 출발할 때, 역 묶음 id → 가장 빠른 도착. */
    public Map<String, Arrival> reachFrom(Map<String, Double> starts) {
        Search s = search(starts);
        int n = hubs.size();
        double[] dist = s.dist();
        int[] transfers = s.transfers();
        Map<String, Arrival> best = new HashMap<>();
        for (int i = 0; i < n; i++) {
            if (Double.isInfinite(dist[i])) {
                continue;
            }
            String g = hubs.get(i).groupId();
            Arrival r = best.get(g);
            if (r == null || dist[i] < r.minutes() - 1e-9
                    || (Math.abs(dist[i] - r.minutes()) <= 1e-9 && transfers[i] < r.transfers())) {
                best.put(g, new Arrival(dist[i], transfers[i], s.origin()[i]));
            }
        }
        return best;
    }
}
