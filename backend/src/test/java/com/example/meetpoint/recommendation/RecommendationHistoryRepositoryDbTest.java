package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.RecommendationProgress.CandidateOutcome;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * 추천 기록 저장소를 로컬 PostGIS(적재된 역 데이터 + Flyway V3)에 실제로 써 본다.
 * backend/.env 의 DB 설정으로 연결되지 않으면 건너뛴다. 만든 행은 끝나면 지운다.
 */
class RecommendationHistoryRepositoryDbTest {

    private static final String PREFIX = "TEST-HISTORY-";
    private static DataSource ds;
    private static JdbcTemplate jdbc;
    private static RecommendationHistoryRepository repo;

    @BeforeAll
    static void connect() throws Exception {
        Path env = Path.of(".env");
        assumeTrue(Files.exists(env), "backend/.env 없음");
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(env)) {
            p.load(in);
        }
        String url = p.getProperty("DB_URL");
        assumeTrue(url != null && !url.isBlank(), "DB_URL 없음");
        DriverManagerDataSource d = new DriverManagerDataSource(url, p.getProperty("DB_USERNAME"),
                p.getProperty("DB_PASSWORD"));
        try (Connection c = d.getConnection()) {
            assumeTrue(c.isValid(2), "DB 연결 안 됨");
        } catch (Exception e) {
            assumeTrue(false, "DB 연결 안 됨: " + e.getMessage());
        }
        ds = d;
        jdbc = new JdbcTemplate(ds);
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT to_regclass('recommendation') IS NOT NULL AND EXISTS (SELECT 1 FROM station_area_metric)",
                Boolean.class)), "V3 미적용 또는 역 데이터 없음");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("dataSource", ds);
        beans.registerSingleton("txManager", new DataSourceTransactionManager(ds));
        StationDataRepository stations = new StationDataRepository(beans.getBeanProvider(DataSource.class),
                new RecommendationProperties("서울", "kakao", 40, 4));
        repo = new RecommendationHistoryRepository(beans.getBeanProvider(DataSource.class),
                beans.getBeanProvider(PlatformTransactionManager.class), stations, JsonMapper.builder().build());
    }

    @AfterAll
    static void cleanup() {
        if (jdbc != null) {
            jdbc.update("DELETE FROM recommendation WHERE id LIKE ?", PREFIX + "%");
        }
    }

    private static List<String> seoulStations(int n) {
        return jdbc.queryForList("SELECT DISTINCT station_group_id FROM station_area_metric ORDER BY 1 LIMIT ?",
                String.class, n);
    }

    @Test
    void storesOwnValuesAndReadsSummaryBack() {
        String id = PREFIX + "A";
        List<String> s = seoulStations(3);
        Instant t0 = Instant.parse("2026-11-19T01:00:00Z");
        repo.create(id, "PURPOSE_FIT", "DINING_MEAL",
                Map.of("subpurposeCode", "DINING_MEAL", "coordinatesStored", false), t0);
        repo.markRunning(id, t0.plusSeconds(1));
        repo.updateStage(id, "ROUTING");
        RecommendationResult result = new RecommendationResult("PARTIAL", "DINING_MEAL",
                new RecommendationResult.Versions("p1-stage1", "s3", "g1", "a1", "2026-09"), List.of(), null, null,
                List.of(), new RecommendationResult.Usage("kakao", 16, 40, 6), null);
        repo.finish(id, "PARTIAL", null, null, result, List.of(
                new CandidateOutcome(s.get(0), new double[] {21.4, Double.NaN}, 97.5, 1, null, List.of("MENU_CHOICE", "CAFE_AFTER"), 2, 97.5, 5),
                new CandidateOutcome(s.get(1), new double[] {30, 28}, 90.0, null, "BLOCKED_BY_LIMIT", List.of()),
                new CandidateOutcome(s.get(2), new double[] {25, 26}, 88.0, null, "ROUTE_NOT_FOUND", List.of())),
                t0.plusSeconds(4));

        var stored = repo.find(id).orElseThrow();
        assertThat(stored.status()).isEqualTo("PARTIAL");
        assertThat(stored.stage()).isEqualTo("DONE");
        assertThat(stored.routeCalls()).isEqualTo(16);
        assertThat(stored.graphVersion()).isEqualTo("g1");
        assertThat(stored.inputSnapshot()).containsEntry("coordinatesStored", false);
        assertThat(stored.candidates()).hasSize(3);
        assertThat(stored.candidates().get(0).rank()).isEqualTo(1);
        assertThat(stored.candidates().get(0).balancedRank()).isEqualTo(5);
        assertThat(stored.candidates().get(0).nearbyRank()).isEqualTo(2);
        assertThat(stored.candidates().get(0).benefitCodes()).containsExactly("MENU_CHOICE", "CAFE_AFTER");
        assertThat(stored.candidates().get(0).name()).isNotBlank();
        assertThat(stored.candidates()).extracting(RecommendationHistoryRepository.StoredCandidate::excludedReason)
                .containsExactlyInAnyOrder(null, "BLOCKED_BY_LIMIT", "ROUTE_NOT_FOUND");
        // 제외된 후보도 점수가 남아야 한다 (rank 가 NULL 이어도)
        assertThat(stored.candidates()).extracting(RecommendationHistoryRepository.StoredCandidate::scoreA)
                .containsExactly(97.5, 90.0, 88.0);
        Integer metrics = jdbc.queryForObject("""
                SELECT count(*) FROM recommendation_metric m JOIN recommendation_candidate c ON c.id = m.candidate_id
                WHERE c.recommendation_id = ?""", Integer.class, id);
        assertThat(metrics).isEqualTo(3 * Subpurpose.DINING_MEAL.weights().size());
        String estimates = jdbc.queryForObject("""
                SELECT estimated_minutes::text FROM recommendation_candidate WHERE recommendation_id = ? AND display_rank = 1""",
                String.class, id);
        assertThat(estimates).isEqualTo("[21.4, null]");
    }

    @Test
    void lateFinishDoesNotOverwriteTimeout() {
        String id = PREFIX + "B";
        Instant t0 = Instant.parse("2026-11-19T02:00:00Z");
        repo.create(id, "MIDPOINT", "CAFE_TALK", Map.of(), t0);
        repo.markRunning(id, t0);
        repo.markTimedOut(id, "5분 초과", t0.plusSeconds(301));
        repo.finish(id, "DONE", null, null, null, List.of(), t0.plusSeconds(400));
        var stored = repo.find(id).orElseThrow();
        assertThat(stored.status()).isEqualTo("FAILED");
        assertThat(stored.errorCode()).isEqualTo("TIMEOUT");
    }

    @Test
    void interruptedJobsBecomeServerRestartFailures() {
        String id = PREFIX + "C";
        repo.create(id, "PURPOSE_FIT", "DINING_MEAL", Map.of(), Instant.now());
        repo.markRunning(id, Instant.now());
        repo.failInterruptedJobs();
        var stored = repo.find(id).orElseThrow();
        assertThat(stored.status()).isEqualTo("FAILED");
        assertThat(stored.errorCode()).isEqualTo("SERVER_RESTART");
        assertThat(stored.finishedAt()).isNotNull();
    }
}
