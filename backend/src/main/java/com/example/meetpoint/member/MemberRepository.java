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

    /** 내 모임 한 줄 (공유 토큰은 member_meeting_link, research R11). */
    /** @param timeDate 확정된 약속 날짜 · 시작(자정부터 분), 확정 전이면 null (W-5 FR-031) */
    /** @param invited 방장이 친구로 초대했고 아직 참여하지 않음 (W-4 US4) */
    public record MyMeeting(String shareToken, String title, String subpurposeCode, boolean host,
                            String confirmedStationName, Instant confirmedAt, Instant createdAt,
                            java.time.LocalDate timeDate, Integer timeStartMin, Integer timeEndMin, boolean invited) {

        public MyMeeting(String shareToken, String title, String subpurposeCode, boolean host,
                         String confirmedStationName, Instant confirmedAt, Instant createdAt,
                         java.time.LocalDate timeDate, Integer timeStartMin, Integer timeEndMin) {
            this(shareToken, title, subpurposeCode, host, confirmedStationName, confirmedAt, createdAt, timeDate,
                    timeStartMin, timeEndMin, false);
        }

        public MyMeeting(String shareToken, String title, String subpurposeCode, boolean host,
                         String confirmedStationName, Instant confirmedAt, Instant createdAt,
                         java.time.LocalDate timeDate, Integer timeStartMin) {
            this(shareToken, title, subpurposeCode, host, confirmedStationName, confirmedAt, createdAt, timeDate,
                    timeStartMin, null);
        }
    }

    /**
     * 내가 주최하거나 회원으로 참여한(또는 친구가 초대한, W-4) 모임, 최신순 (data-model.md "내 모임 목록 질의").
     * 링크가 보관된 모임만 나온다 — 링크 없이는 화면에서 열 수 없기 때문이다.
     */
    public java.util.List<MyMeeting> myMeetings(long memberId) {
        return jdbc().query("""
                SELECT l.share_token, m.title, m.subpurpose_code, m.owner_member_id = l.member_id,
                       m.confirmed_station_name, m.confirmed_at, m.created_at, m.time_date, m.time_start_min,
                       m.time_end_min,
                       NOT (m.owner_member_id IS NOT DISTINCT FROM l.member_id
                            OR EXISTS (SELECT 1 FROM participant p WHERE p.meeting_id = m.id AND p.member_id = l.member_id))
                  FROM member_meeting_link l JOIN meeting m ON m.id = l.meeting_id
                 WHERE l.member_id = ?
                   AND (m.owner_member_id = l.member_id
                        OR EXISTS (SELECT 1 FROM participant p WHERE p.meeting_id = m.id AND p.member_id = l.member_id)
                        OR EXISTS (SELECT 1 FROM meeting_invite i WHERE i.meeting_id = m.id AND i.member_id = l.member_id))
                 ORDER BY m.created_at DESC, m.id DESC""",
                (rs, i) -> new MyMeeting(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                        rs.getString(5), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(),
                        rs.getTimestamp(7).toInstant(), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(),
                        rs.getObject(9, Integer.class), rs.getObject(10, Integer.class), rs.getBoolean(11)), memberId);
    }

    /** 탈퇴: 회원 삭제. 내 장소는 CASCADE, 모임 · 참여자의 회원 연결은 SET NULL (V13). */
    public void delete(long id) {
        jdbc().update("DELETE FROM member WHERE id = ?", id);
    }
}
