package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * saved_place (Flyway V13). 모든 질의에 {@code member_id = 나} 조건을 건다 — 남의 장소는 없는 것과 같다(404).
 * 좌표는 본인 응답에만 쓰고 로그 · 추천 기록에 남기지 않는다 (001-member FR-025, FR-026).
 */
@Repository
public class SavedPlaceRepository {

    private final JdbcTemplate jdbc;

    public SavedPlaceRepository(ObjectProvider<DataSource> dataSource) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
    }

    public record SavedPlace(long id, String label, String displayName, double lat, double lng) {
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 회원 기능을 쓸 수 없습니다 (nodb 프로필).");
        }
        return jdbc;
    }

    private static final String COLUMNS = "id, label, display_name, ST_Y(point), ST_X(point)";

    public List<SavedPlace> list(long memberId) {
        return jdbc().query("SELECT " + COLUMNS + " FROM saved_place WHERE member_id = ? ORDER BY created_at, id",
                (rs, i) -> new SavedPlace(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getDouble(4),
                        rs.getDouble(5)), memberId);
    }

    public Optional<SavedPlace> find(long memberId, long id) {
        return jdbc().query("SELECT " + COLUMNS + " FROM saved_place WHERE member_id = ? AND id = ?",
                (rs, i) -> new SavedPlace(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getDouble(4),
                        rs.getDouble(5)), memberId, id).stream().findFirst();
    }

    /**
     * 상한 안에서만 추가한다. 회원 행을 잠가 같은 회원의 동시 추가가 상한을 넘지 않게 한다.
     *
     * @return 새 id, 상한에 닿았으면 빈 값
     */
    public Optional<Long> insertWithinLimit(long memberId, int limit, String label, String displayName, double lat,
                                            double lng) {
        jdbc().queryForList("SELECT id FROM member WHERE id = ? FOR UPDATE", Long.class, memberId);
        Integer n = jdbc().queryForObject("SELECT count(*) FROM saved_place WHERE member_id = ?", Integer.class,
                memberId);
        if (n != null && n >= limit) {
            return Optional.empty();
        }
        return Optional.ofNullable(jdbc().queryForObject("""
                INSERT INTO saved_place (member_id, label, display_name, point)
                VALUES (?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)) RETURNING id""", Long.class,
                memberId, label, displayName, lng, lat));
    }

    public boolean update(long memberId, long id, String label, String displayName, double lat, double lng) {
        return jdbc().update("""
                UPDATE saved_place SET label = ?, display_name = ?, point = ST_SetSRID(ST_MakePoint(?, ?), 4326),
                    updated_at = now()
                WHERE member_id = ? AND id = ?""", label, displayName, lng, lat, memberId, id) > 0;
    }

    public boolean delete(long memberId, long id) {
        return jdbc().update("DELETE FROM saved_place WHERE member_id = ? AND id = ?", memberId, id) > 0;
    }
}
