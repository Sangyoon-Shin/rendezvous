package com.example.meetpoint.health;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * DB 연결과 PostGIS 확장 상태를 확인한다.
 * DataSource 빈이 없으면(nodb 프로필) NOT_CONFIGURED, 연결이 실패하면 DOWN 과 원인을 반환한다.
 */
@Component
public class DatabaseStatusChecker {

    private static final Logger log = LoggerFactory.getLogger(DatabaseStatusChecker.class);
    private static final int VALIDATION_TIMEOUT_SECONDS = 2;

    private final ObjectProvider<DataSource> dataSourceProvider;

    public DatabaseStatusChecker(ObjectProvider<DataSource> dataSourceProvider) {
        this.dataSourceProvider = dataSourceProvider;
    }

    public ComponentStatus check() {
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource == null) {
            return new ComponentStatus(ComponentStatus.Status.NOT_CONFIGURED,
                    "DataSource 미구성 (nodb 프로필)");
        }
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(VALIDATION_TIMEOUT_SECONDS)) {
                return new ComponentStatus(ComponentStatus.Status.DOWN, "연결 검증 실패");
            }
            // 연결은 됐지만 PostGIS 확장이 없는 경우를 '연결 실패'와 구분한다
            try {
                return new ComponentStatus(ComponentStatus.Status.UP, "PostGIS " + postgisVersion(connection));
            } catch (SQLException e) {
                log.warn("Database connected but PostGIS check failed: {}", e.getMessage());
                return new ComponentStatus(ComponentStatus.Status.DOWN,
                        "DB 연결됨, PostGIS 확인 실패: " + e.getSQLState());
            }
        } catch (SQLException e) {
            log.warn("Database health check failed: {}", e.getMessage());
            return new ComponentStatus(ComponentStatus.Status.DOWN, "연결 실패: " + e.getSQLState());
        }
    }

    private String postgisVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT postgis_lib_version()")) {
            return rs.next() ? rs.getString(1) : "unknown";
        }
    }
}
