package com.example.meetpoint.member;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Properties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 로컬 PostGIS 가 떠 있고 V13 이 적용됐을 때만 회원 DB 테스트를 돌린다 (MeetingDbTest 와 같은 방식). */
final class LocalDb {

    private LocalDb() {
    }

    static JdbcTemplate require() throws Exception {
        Path env = Path.of(".env");
        assumeTrue(Files.exists(env), "backend/.env 없음");
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(env)) {
            p.load(in);
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(p.getProperty("DB_URL"), p.getProperty("DB_USERNAME"),
                p.getProperty("DB_PASSWORD"));
        try (Connection c = ds.getConnection()) {
            assumeTrue(c.isValid(2));
        } catch (Exception e) {
            assumeTrue(false, "DB 연결 안 됨");
        }
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('member') IS NOT NULL", Boolean.class)),
                "V13 미적용");
        return jdbc;
    }

    /** 테스트가 만든 개발용 회원과 그 회원의 모임을 지운다. */
    static void cleanup(JdbcTemplate jdbc, String nicknamePrefix) {
        jdbc.update("""
                DELETE FROM meeting WHERE owner_member_id IN (SELECT id FROM member WHERE kakao_id LIKE 'dev-%' AND nickname LIKE ?)""",
                nicknamePrefix + "%");
        jdbc.update("DELETE FROM member WHERE kakao_id LIKE 'dev-%' AND nickname LIKE ?", nicknamePrefix + "%");
    }
}
