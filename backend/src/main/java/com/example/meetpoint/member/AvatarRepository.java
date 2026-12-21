package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 프로필 사진 (V20 member_avatar). 사진 한 장만, 바꾸면 덮어쓴다. */
@Repository
public class AvatarRepository {

    public record Avatar(String contentType, byte[] data, long version) {
    }

    private final JdbcTemplate jdbc;

    public AvatarRepository(ObjectProvider<DataSource> dataSource) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 프로필 사진을 쓸 수 없어요 (nodb 프로필).");
        }
        return jdbc;
    }

    public Optional<Avatar> find(long memberId) {
        return jdbc().query("SELECT content_type, data, updated_at FROM member_avatar WHERE member_id = ?",
                (rs, i) -> new Avatar(rs.getString(1), rs.getBytes(2), rs.getTimestamp(3).getTime()), memberId).stream().findFirst();
    }

    /** 사진이 있으면 바뀐 시각(캐시 구분용), 없으면 빈 값 */
    public Optional<Long> version(long memberId) {
        return jdbc().query("SELECT updated_at FROM member_avatar WHERE member_id = ?",
                (rs, i) -> rs.getTimestamp(1).getTime(), memberId).stream().findFirst();
    }

    public void save(long memberId, String contentType, byte[] data) {
        jdbc().update("""
                INSERT INTO member_avatar (member_id, content_type, data, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (member_id) DO UPDATE SET content_type = EXCLUDED.content_type, data = EXCLUDED.data, updated_at = now()""",
                memberId, contentType, data);
    }

    public void delete(long memberId) {
        jdbc().update("DELETE FROM member_avatar WHERE member_id = ?", memberId);
    }
}
