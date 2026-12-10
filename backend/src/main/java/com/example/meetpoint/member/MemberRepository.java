package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * member (Flyway V13). 카카오 회원번호와 닉네임만 다룬다 (specs/001-member/data-model.md).
 * 카카오 회원번호는 식별에만 쓰고 응답 · 로그에 내보내지 않는다.
 */
@Repository
public class MemberRepository {

    private final JdbcTemplate jdbc;

    public MemberRepository(ObjectProvider<DataSource> dataSource) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
    }

    public record Member(long id, String nickname, Instant createdAt) {
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 회원 기능을 쓸 수 없습니다 (nodb 프로필).");
        }
        return jdbc;
    }

    /**
     * 카카오 회원번호로 회원을 찾거나 만든다. 같은 회원번호로 동시에 와도 회원은 하나 (UNIQUE + ON CONFLICT).
     * 이미 있는 회원의 닉네임은 바꾸지 않는다 (랑데부 닉네임은 회원이 따로 고친다, spec US6-1).
     */
    public long upsertByKakaoId(String kakaoId, String nickname) {
        Long id = jdbc().queryForObject("""
                INSERT INTO member (kakao_id, nickname) VALUES (?, ?)
                ON CONFLICT (kakao_id) DO UPDATE SET last_login_at = now()
                RETURNING id""", Long.class, kakaoId, nickname);
        return id == null ? -1 : id;
    }

    public Optional<Member> findById(long id) {
        return jdbc().query("SELECT id, nickname, created_at FROM member WHERE id = ?",
                (rs, i) -> new Member(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant()), id)
                .stream().findFirst();
    }

    /** 카카오 연결 끊기용. 응답 · 로그에 쓰지 않는다. */
    public Optional<String> kakaoId(long id) {
        return jdbc().queryForList("SELECT kakao_id FROM member WHERE id = ?", String.class, id).stream().findFirst();
    }

    public void updateNickname(long id, String nickname) {
        jdbc().update("UPDATE member SET nickname = ? WHERE id = ?", nickname, id);
    }

    /** 확정 전 주최 모임 수 (탈퇴 가능 여부, spec US6-3). */
    public int activeHostedMeetings(long memberId) {
        Integer n = jdbc().queryForObject(
                "SELECT count(*) FROM meeting WHERE owner_member_id = ? AND confirmed_at IS NULL", Integer.class, memberId);
        return n == null ? 0 : n;
    }

    /** 탈퇴: 회원 삭제. 내 장소는 CASCADE, 모임 · 참여자의 회원 연결은 SET NULL (V13). */
    public void delete(long id) {
        jdbc().update("DELETE FROM member WHERE id = ?", id);
    }
}
