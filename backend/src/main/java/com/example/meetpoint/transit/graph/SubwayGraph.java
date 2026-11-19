package com.example.meetpoint.transit.graph;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 지하철 그래프 (노선별 역 노드 + RIDE/TRANSFER 간선). 불변이며 여러 요청이 함께 쓴다.
 * 간선 시간은 열차 탑승·환승 시간만이다(대기 없음). 후보 축소용 추정에만 쓰고 화면에 보여주지 않는다 (명세서 8.3).
 */
public final class SubwayGraph {

    public record Hub(String id, String lineCode, String lineName, String name, String groupId) {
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

    /**
     * 출발 역 묶음의 모든 노선 노드에서 동시에 출발하는 다익스트라 (명세서 8.3 다중 출발점).
     * 같은 시간이면 환승이 적은 경로를 남긴다. 반환: 역 묶음 id → 가장 빠른 노드의 시간.
     */
    public Map<String, Reach> reachFrom(String originGroupId) {
        int n = hubs.size();
        double[] dist = new double[n];
        int[] transfers = new int[n];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        PriorityQueue<double[]> pq = new PriorityQueue<>((a, b) -> a[0] != b[0]
                ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        for (int s : groupHubs.getOrDefault(originGroupId, List.of())) {
            dist[s] = 0;
            pq.add(new double[] {0, 0, s});
        }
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
                    pq.add(new double[] {nd, nt, e.to()});
                }
            }
        }
        Map<String, Reach> best = new HashMap<>();
        for (int i = 0; i < n; i++) {
            if (Double.isInfinite(dist[i])) {
                continue;
            }
            String g = hubs.get(i).groupId();
            Reach r = best.get(g);
            if (r == null || dist[i] < r.minutes() - 1e-9
                    || (Math.abs(dist[i] - r.minutes()) <= 1e-9 && transfers[i] < r.transfers())) {
                best.put(g, new Reach(dist[i], transfers[i]));
            }
        }
        return best;
    }
}
