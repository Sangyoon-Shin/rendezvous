package com.example.meetpoint.area;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.recommendation.RecommendationProperties;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * station_group / transit_hub / subway_edge / station_area_metric 을 읽어 메모리에 둔다 (Python 이 적재, Spring 은 읽기만).
 * 처음 요청 때 한 번 읽는다. 데이터를 다시 적재하면 백엔드를 재시작한다.
 */
@Component
public class StationDataRepository {

    private static final Logger log = LoggerFactory.getLogger(StationDataRepository.class);

    private final ObjectProvider<DataSource> dataSource;
    private final RecommendationProperties props;
    private volatile StationData cached;

    public StationDataRepository(ObjectProvider<DataSource> dataSource, RecommendationProperties props) {
        this.dataSource = dataSource;
        this.props = props;
    }

    public StationData get() {
        StationData d = cached;
        if (d == null) {
            synchronized (this) {
                if (cached == null) {
                    cached = load();
                }
                d = cached;
            }
        }
        return d;
    }

    /**
     * 원천 좌표 파일은 한국철도공사 노선 역에 "역"을 붙이고(신도림역) 다른 운영사는 붙이지 않는다(강남).
     * 화면에는 붙이지 않은 이름으로 통일한다. "서울역"은 그대로 둔다.
     */
    public static String displayName(String raw) {
        if (raw == null || raw.length() <= 2 || !raw.endsWith("역") || raw.equals("서울역")) {
            return raw;
        }
        return raw.substring(0, raw.length() - 1);
    }

    private StationData load() {
        DataSource ds = dataSource.getIfAvailable();
        if (ds == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                    "DB 가 구성되지 않아 추천 데이터를 읽을 수 없습니다 (nodb 프로필).");
        }
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        List<SubwayGraph.Hub> hubs = jdbc.query(
                "SELECT id, line_code, line_name, name, station_group_id FROM transit_hub ORDER BY id",
                (rs, i) -> new SubwayGraph.Hub(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5)));
        if (hubs.isEmpty()) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                    "지하철 그래프가 적재되지 않았습니다: python -m pipeline.db.load_stage1");
        }
        List<SubwayGraph.EdgeRow> edges = jdbc.query("SELECT from_hub, to_hub, minutes, kind FROM subway_edge",
                (rs, i) -> new SubwayGraph.EdgeRow(rs.getString(1), rs.getString(2), rs.getDouble(3),
                        "TRANSFER".equals(rs.getString(4))));
        String version = jdbc.queryForObject("SELECT max(graph_version) FROM transit_hub", String.class);
        SubwayGraph graph = new SubwayGraph(hubs, edges, version);

        Map<String, TreeSet<String>> lines = new HashMap<>();
        hubs.forEach(h -> lines.computeIfAbsent(h.groupId(), k -> new TreeSet<>()).add(h.lineName()));
        Map<String, Map<String, Double>> metrics = new HashMap<>();
        String[] meta = new String[2];
        jdbc.query("SELECT station_group_id, metric_code, raw_value, data_as_of, analysis_version "
                + "FROM station_area_metric", rs -> {
            double v = rs.getDouble(3);
            metrics.computeIfAbsent(rs.getString(1), k -> new HashMap<>())
                    .put(rs.getString(2), rs.wasNull() ? null : v);
            meta[0] = rs.getString(4);
            meta[1] = rs.getString(5);
        });
        Map<String, StationArea> areas = new HashMap<>();
        jdbc.query("""
                SELECT id, name, ST_Y(point), ST_X(point), address, ST_Y(area_point), ST_X(area_point), area_walk_minutes
                FROM station_group""", rs -> {
            String id = rs.getString(1);
            Double areaLat = (Double) rs.getObject(6);
            Double areaLon = (Double) rs.getObject(7);
            java.math.BigDecimal walk = rs.getBigDecimal(8);
            areas.put(id, new StationArea(id, displayName(rs.getString(2)),
                    List.copyOf(lines.getOrDefault(id, new TreeSet<>())),
                    rs.getDouble(3), rs.getDouble(4), rs.getString(5), metrics.getOrDefault(id, Map.of()),
                    areaLat, areaLon, walk == null ? null : walk.doubleValue()));
        });
        Map<String, DistrictProfile> profiles = new HashMap<>();
        jdbc.query("SELECT station_group_id, district_name, description, purposes::text FROM station_district_profile",
                rs -> {
                    profiles.put(rs.getString(1), new DistrictProfile(rs.getString(2), rs.getString(3),
                            purposes(rs.getString(4))));
                });
        log.info("Station data loaded: graph={}, hubs={}, edges={}, areas={}, areasWithMetrics={}, districtProfiles={}",
                version, hubs.size(), edges.size(), areas.size(), metrics.size(), profiles.size());
        return new StationData(graph, Map.copyOf(areas), props.region(), meta[0], meta[1], Map.copyOf(profiles));
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** purposes JSONB (문자열 배열) → 목록. */
    static List<String> purposes(String json) {
        return json == null ? List.of() : List.of(JSON.readValue(json, String[].class));
    }
}
