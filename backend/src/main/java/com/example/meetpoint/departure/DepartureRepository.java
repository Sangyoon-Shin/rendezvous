package com.example.meetpoint.departure;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 귀가 마감 (Flyway V17) 과 추정 모드용 그래프 추정 시간 읽기 (specs/006-departure-time data-model.md).
 * 귀가 마감을 바꿔도 participant.version 은 올리지 않는다 (경로 입력이 아님, research R3).
 */
@Repository
public class DepartureRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public DepartureRepository(ObjectProvider<DataSource> dataSource, ObjectMapper mapper) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
        this.mapper = mapper;
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 모임 기능을 쓸 수 없습니다 (nodb 프로필).");
        }
        return jdbc;
    }

    /** 모임 참여자 id → 귀가 마감(분). 마감 없는 참여자도 키는 있고 값이 null. */
    public Map<Long, Integer> homeBys(long meetingId) {
        Map<Long, Integer> out = new HashMap<>();
        jdbc().query("SELECT id, home_by_min FROM participant WHERE meeting_id = ?", rs -> {
            int v = rs.getInt(2);
            Integer minutes = rs.wasNull() ? null : v;   // wasNull 은 바로 앞에 읽은 열 기준
            out.put(rs.getLong(1), minutes);
        }, meetingId);
        return out;
    }

    public void saveHomeBy(long participantId, Integer minutes, Instant at) {
        jdbc().update("UPDATE participant SET home_by_min = ?, home_by_at = ? WHERE id = ?",
                minutes, minutes == null ? null : Timestamp.from(at), participantId);
    }

    /**
     * 추정 모드(TRANSIT_PROVIDER=estimate)에서만 쓴다: 그 추천의 그 후보에 대한 참여자별 그래프 추정 시간.
     * 참여자 id → 분. 기록이 없으면 빈 값.
     */
    public Optional<Map<Long, Double>> estimatedMinutes(String recommendationId, String stationGroupId) {
        List<Map<Long, Double>> rows = jdbc().query("""
                SELECT c.estimated_minutes::text, (r.input_snapshot -> 'participants')::text
                FROM recommendation_candidate c JOIN recommendation r ON r.id = c.recommendation_id
                WHERE c.recommendation_id = ? AND c.station_group_id = ? LIMIT 1""", (rs, i) -> {
            JsonNode minutes = mapper.readTree(rs.getString(1));
            String ps = rs.getString(2);
            JsonNode people = ps == null ? null : mapper.readTree(ps);
            Map<Long, Double> out = new HashMap<>();
            if (people == null || !people.isArray()) {
                return out;
            }
            for (int k = 0; k < people.size() && k < minutes.size(); k++) {
                JsonNode id = people.get(k).get("participantId");
                if (id != null && id.isNumber() && minutes.get(k).isNumber()) {
                    out.put(id.asLong(), minutes.get(k).asDouble());
                }
            }
            return out;
        }, recommendationId, stationGroupId);
        return rows.stream().findFirst();
    }
}
