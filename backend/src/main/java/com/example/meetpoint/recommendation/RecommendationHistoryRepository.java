package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.RecommendationProgress.CandidateOutcome;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * 추천 기록 (recommendation / recommendation_candidate / recommendation_metric, Flyway V3, D-28).
 *
 * <p>우리가 계산한 값만 쓴다 (명세서 17.4). 카카오 경로·시간·장소, 출발 좌표·이름은 받지도 쓰지도 않는다.
 * DB 가 없는 실행(nodb 프로필)에서는 아무것도 하지 않는다. 기록 실패는 추천 자체를 막지 않고 로그만 남긴다.
 */
@Repository
public class RecommendationHistoryRepository {

    private static final Logger log = LoggerFactory.getLogger(RecommendationHistoryRepository.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final StationDataRepository stations;
    private final ObjectMapper mapper;

    public RecommendationHistoryRepository(ObjectProvider<DataSource> dataSource,
                                           ObjectProvider<PlatformTransactionManager> txManager,
                                           StationDataRepository stations, ObjectMapper mapper) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
        PlatformTransactionManager tm = txManager.getIfAvailable();
        this.tx = tm == null ? null : new TransactionTemplate(tm);
        this.stations = stations;
        this.mapper = mapper;
    }

    public boolean enabled() {
        return jdbc != null;
    }

    /** 저장된 후보 하나 (요약 조회용). */
    public record StoredCandidate(String stationGroupId, String name, Integer rank, Double scoreA,
                                  List<String> benefitCodes, String excludedReason, Integer balancedRank, Integer nearbyRank) {
    }

    /** DB 에만 남은 추천 (메모리 결과가 지워졌거나 서버가 다시 시작된 뒤). */
    public record StoredRecommendation(String id, String method, String status, String stage, String errorCode,
                                       String errorMessage, String subpurposeCode, Map<String, Object> inputSnapshot,
                                       String policyVersion, String scoringVersion, String graphVersion,
                                       int routeCalls, int placeCalls, Instant createdAt, Instant finishedAt,
                                       List<StoredCandidate> candidates,
                                       @com.fasterxml.jackson.annotation.JsonIgnore Long meetingId) {
    }

    // ------------------------------------------------------------ 쓰기

    public void create(String id, String method, String subpurposeCode, Map<String, Object> snapshot, Instant createdAt) {
        create(id, method, subpurposeCode, snapshot, createdAt, null);
    }

    /** @param meetingId 모임 추천이면 모임 id (모임당 활성 작업 1개는 DB 부분 유일 인덱스로도 보장) */
    public void create(String id, String method, String subpurposeCode, Map<String, Object> snapshot, Instant createdAt,
                       Long meetingId) {
        run("create", () -> jdbc.update("""
                INSERT INTO recommendation (id, method, status, stage, subpurpose_code, input_snapshot, created_at,
                    meeting_id)
                VALUES (?, ?, 'PENDING', 'QUEUED', ?, ?::jsonb, ?, ?)""",
                id, method, subpurposeCode, mapper.writeValueAsString(snapshot), Timestamp.from(createdAt), meetingId));
    }

    public void markRunning(String id, Instant startedAt) {
        run("markRunning", () -> jdbc.update(
                "UPDATE recommendation SET status = 'RUNNING', started_at = ? WHERE id = ? AND status = 'PENDING'",
                Timestamp.from(startedAt), id));
    }

    public void updateStage(String id, String stage) {
        run("updateStage", () -> jdbc.update(
                "UPDATE recommendation SET stage = ? WHERE id = ? AND status = 'RUNNING'", stage, id));
    }

    /** 끝난 작업: 상태·버전·호출 수와 후보·지표를 한 트랜잭션으로. 이미 끝난(시간 초과) 행은 바꾸지 않는다. */
    public void finish(String id, String status, String errorCode, String errorMessage, RecommendationResult result,
                       List<CandidateOutcome> outcomes, Instant finishedAt) {
        run("finish", () -> tx.executeWithoutResult(s -> {
            RecommendationResult.Versions v = result == null ? null : result.versions();
            RecommendationResult.Usage u = result == null ? null : result.usage();
            int updated = jdbc.update("""
                    UPDATE recommendation SET status = ?, stage = 'DONE', error_code = ?, error_message = ?,
                        policy_version = ?, scoring_version = ?, graph_version = ?, analysis_version = ?, data_as_of = ?,
                        transit_provider = ?, route_calls = ?, place_calls = ?, result_count = ?, finished_at = ?
                    WHERE id = ? AND finished_at IS NULL""",
                    status, errorCode, truncate(errorMessage), v == null ? null : v.policyVersion(),
                    v == null ? null : v.scoringVersion(), v == null ? null : v.graphVersion(),
                    v == null ? null : v.analysisVersion(), v == null ? null : v.dataAsOf(),
                    u == null ? null : u.transitProvider(), u == null ? 0 : u.routeCalls(),
                    u == null ? 0 : u.placeSearchCalls(),
                    result == null || result.recommendations() == null ? null : result.recommendations().size(),
                    Timestamp.from(finishedAt), id);
            if (updated == 0 || outcomes == null || result == null) {
                return;
            }
            Subpurpose purpose = Subpurpose.valueOf(result.subpurposeCode());
            for (CandidateOutcome o : outcomes) {
                insertCandidate(id, o, purpose);
            }
        }));
    }

    private void insertCandidate(String recommendationId, CandidateOutcome o, Subpurpose purpose) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        String estimates = mapper.writeValueAsString(Arrays.stream(o.estimatedMinutes())
                .mapToObj(m -> Double.isFinite(m) ? (Object) (Math.round(m * 10) / 10.0) : null).toList());
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    INSERT INTO recommendation_candidate (recommendation_id, station_group_id, display_rank, score_a,
                        final_score, estimated_minutes, benefit_codes, excluded_reason, nearby_rank, balanced_rank)
                    VALUES (?, ?, ?, ?, ?, ?::jsonb, string_to_array(?, ','), ?, ?, ?)""", new String[] {"id"});
            ps.setString(1, recommendationId);
            ps.setString(2, o.stationGroupId());
            ps.setObject(3, o.rank());
            ps.setDouble(4, o.scoreA());
            // 큰 번화가 기준 최종 점수 (D-62). 제한을 통과하지 못한 후보도 목적 점수를 기록한다.
            ps.setDouble(5, o.finalScore() != null ? o.finalScore() : o.scoreA());
            ps.setString(6, estimates);
            ps.setString(7, String.join(",", o.benefitCodes()));
            ps.setString(8, o.excludedReason());
            ps.setObject(9, o.nearbyRank());
            ps.setObject(10, o.balancedRank());
            return ps;
        }, key);
        long candidateId = key.getKey().longValue();
        StationArea area = stations.get().area(o.stationGroupId());
        if (area == null) {
            return;
        }
        for (RecommendationResult.Metric m : RecommendationRules.metrics(area, purpose)) {
            jdbc.update("""
                    INSERT INTO recommendation_metric (candidate_id, metric_code, raw_value, score, status, quality)
                    VALUES (?, ?, ?, ?, ?, ?)""",
                    candidateId, m.code(), m.rawValue(), m.score(), m.status(), m.quality());
        }
    }

    /** 실행 중에 시간 초과로 끝낸 작업. */
    public void markTimedOut(String id, String message, Instant at) {
        run("markTimedOut", () -> jdbc.update("""
                UPDATE recommendation SET status = 'FAILED', stage = 'DONE', error_code = 'TIMEOUT', error_message = ?,
                    finished_at = ? WHERE id = ? AND finished_at IS NULL""", message, Timestamp.from(at), id));
    }

    /** 서버 재시작: 남아 있던 대기·실행 작업은 다시 돌리지 않고 실패로 바꾼다 (명세서 14.3, 호출 예산 중복 방지). */
    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedJobs() {
        run("failInterrupted", () -> {
            int n = jdbc.update("""
                    UPDATE recommendation SET status = 'FAILED', stage = 'DONE', error_code = 'SERVER_RESTART',
                        error_message = '서버가 다시 시작되어 추천이 중단됐어요. 다시 추천받아 주세요.', finished_at = now()
                    WHERE status IN ('PENDING', 'RUNNING')""");
            if (n > 0) {
                log.info("Marked {} interrupted recommendation job(s) as FAILED(SERVER_RESTART)", n);
            }
        });
    }

    // ------------------------------------------------------------ 읽기

    public Optional<StoredRecommendation> find(String id) {
        if (!enabled()) {
            return Optional.empty();
        }
        List<StoredRecommendation> rows = jdbc.query("""
                SELECT id, method, status, stage, error_code, error_message, subpurpose_code, input_snapshot::text,
                       policy_version, scoring_version, graph_version, route_calls, place_calls, created_at, finished_at,
                       meeting_id
                FROM recommendation WHERE id = ?""", (rs, i) -> {
            Timestamp finished = rs.getTimestamp(15);
            long meeting = rs.getLong(16);
            Long meetingId = rs.wasNull() ? null : meeting;
            @SuppressWarnings("unchecked")
            Map<String, Object> snapshot = mapper.readValue(rs.getString(8), Map.class);
            return new StoredRecommendation(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                    rs.getString(5), rs.getString(6), rs.getString(7), snapshot, rs.getString(9),
                    rs.getString(10), rs.getString(11), rs.getInt(12), rs.getInt(13),
                    rs.getTimestamp(14).toInstant(), finished == null ? null : finished.toInstant(), List.of(),
                    meetingId);
        }, id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        List<StoredCandidate> candidates = new ArrayList<>(jdbc.query("""
                SELECT c.station_group_id, g.name, c.display_rank, c.score_a, array_to_string(c.benefit_codes, ','),
                       c.excluded_reason, c.balanced_rank, c.nearby_rank
                FROM recommendation_candidate c JOIN station_group g ON g.id = c.station_group_id
                WHERE c.recommendation_id = ? ORDER BY c.display_rank NULLS LAST, c.score_a DESC""", (rs, i) -> {
            Integer rank = (Integer) rs.getObject(3);
            double score = rs.getDouble(4);
            Double scoreA = rs.wasNull() ? null : score;   // wasNull 은 바로 앞에 읽은 열 기준
            String codes = rs.getString(5);
            List<String> benefits = codes == null || codes.isEmpty() ? List.of() : List.of(codes.split(","));
            String stationId = rs.getString(1);
            String name = StationDataRepository.displayName(rs.getString(2));
            if (benefits.contains(WalkCourses.EVIDENCE_CODE)) {
                name = WalkCourses.meetingPoint(stationId, name);
            }
            return new StoredCandidate(stationId, name, rank, scoreA, benefits, rs.getString(6),
                    (Integer) rs.getObject(7), (Integer) rs.getObject(8));
        }, id));
        StoredRecommendation r = rows.get(0);
        return Optional.of(new StoredRecommendation(r.id(), r.method(), r.status(), r.stage(), r.errorCode(),
                r.errorMessage(), r.subpurposeCode(), r.inputSnapshot(), r.policyVersion(), r.scoringVersion(),
                r.graphVersion(), r.routeCalls(), r.placeCalls(), r.createdAt(), r.finishedAt(), candidates,
                r.meetingId()));
    }

    // ------------------------------------------------------------ 공통

    @FunctionalInterface
    private interface Work {
        void run() throws Exception;
    }

    private void run(String what, Work work) {
        if (!enabled()) {
            return;
        }
        try {
            work.run();
        } catch (Exception e) {
            log.warn("Recommendation history {} failed: {}", what, e.getMessage());
        }
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 300 ? s : s.substring(0, 300);
    }
}
