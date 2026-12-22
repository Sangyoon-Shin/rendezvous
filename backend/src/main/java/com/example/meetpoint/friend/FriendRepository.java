package com.example.meetpoint.friend;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 친구 · 요청 · 그룹 · 초대 (Flyway V18, specs/002-friends plan R1 ~ R5).
 * 그룹 질의에는 모두 {@code owner_member = 나} 조건을 건다 — 남의 그룹은 없는 것과 같다(404).
 */
@Repository
public class FriendRepository {

    /** 친구에게 보이는 사람 정보: 닉네임과 친구 코드뿐 (회원 번호는 서버 안에서만). */
    public record Person(long id, String nickname, String code) {
    }

    /**
     * @param met     올해 함께 확정된 모임 수
     * @param lastMet 마지막으로 함께한 약속 날짜 (오늘까지, 없으면 null)
     */
    public record Friend(long id, String nickname, String code, int met, LocalDate lastMet) {
    }

    /** 친구와 함께한 확정 모임 한 건. date 는 약속 날짜, 시간을 정하지 않은 모임은 장소를 확정한 날. shareToken 은 내가 가진 링크(없으면 null). */
    public record Shared(long meetingId, String title, String subpurposeCode, LocalDate date, Integer startMin,
                         String place, String shareToken) {
    }

    /** @param code 내 친구일 때만 친구 코드, 아니면 null */
    public record Companion(String nickname, String code) {
    }

    public record Group(long id, String name, int count) {
    }

    private final JdbcTemplate jdbc;

    public FriendRepository(ObjectProvider<DataSource> dataSource) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 친구 기능을 쓸 수 없습니다 (nodb 프로필).");
        }
        return jdbc;
    }

    // ------------------------------------------------------------ 친구 코드 (R1)

    public Optional<String> codeOf(long memberId) {
        return jdbc().query("SELECT friend_code FROM member WHERE id = ?", (rs, i) -> rs.getString(1), memberId)
                .stream().filter(c -> c != null).findFirst();
    }

    /** @return 코드를 넣었으면 true, 이미 다른 회원이 쓰는 코드면 false (호출자가 새 코드로 다시) */
    public boolean setCodeIfEmpty(long memberId, String code) {
        try {
            return jdbc().update("UPDATE member SET friend_code = ? WHERE id = ? AND friend_code IS NULL", code, memberId) == 1;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public Optional<Person> byCode(String code) {
        return jdbc().query("SELECT id, nickname, friend_code FROM member WHERE friend_code = ?",
                (rs, i) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3)), code).stream().findFirst();
    }

    // ------------------------------------------------------------ 관계 · 요청 (R2)

    public boolean areFriends(long a, long b) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM friendship WHERE member_low = ? AND member_high = ?",
                Integer.class, Math.min(a, b), Math.max(a, b));
        return n != null && n > 0;
    }

    public int friendCount(long memberId) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM friendship WHERE member_low = ? OR member_high = ?",
                Integer.class, memberId, memberId);
        return n == null ? 0 : n;
    }

    public int receivedCount(long memberId) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM friend_request WHERE to_member = ?", Integer.class, memberId);
        return n == null ? 0 : n;
    }

    public boolean hasRequest(long from, long to) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM friend_request WHERE from_member = ? AND to_member = ?",
                Integer.class, from, to);
        return n != null && n > 0;
    }

    public void addRequest(long from, long to) {
        jdbc().update("INSERT INTO friend_request (from_member, to_member) VALUES (?, ?) ON CONFLICT DO NOTHING", from, to);
    }

    public boolean deleteRequest(long from, long to) {
        return jdbc().update("DELETE FROM friend_request WHERE from_member = ? AND to_member = ?", from, to) > 0;
    }

    /** 친구로 만들고 양쪽 요청을 지운다. */
    public void makeFriends(long a, long b) {
        jdbc().update("INSERT INTO friendship (member_low, member_high) VALUES (?, ?) ON CONFLICT DO NOTHING",
                Math.min(a, b), Math.max(a, b));
        jdbc().update("DELETE FROM friend_request WHERE (from_member = ? AND to_member = ?) OR (from_member = ? AND to_member = ?)",
                a, b, b, a);
    }

    /** 친구를 끊고 서로의 그룹에서 뺀다. */
    public boolean unfriend(long a, long b) {
        int n = jdbc().update("DELETE FROM friendship WHERE member_low = ? AND member_high = ?", Math.min(a, b), Math.max(a, b));
        jdbc().update("""
                DELETE FROM friend_group_member gm USING friend_group g
                 WHERE gm.group_id = g.id AND ((g.owner_member = ? AND gm.friend_member = ?)
                                            OR (g.owner_member = ? AND gm.friend_member = ?))""", a, b, b, a);
        jdbc().update("DELETE FROM friend_favorite WHERE (owner_member = ? AND friend_member = ?) OR (owner_member = ? AND friend_member = ?)",
                a, b, b, a);
        return n > 0;
    }

    public List<Person> received(long memberId) {
        return jdbc().query("""
                SELECT m.id, m.nickname, m.friend_code FROM friend_request r JOIN member m ON m.id = r.from_member
                 WHERE r.to_member = ? ORDER BY r.created_at DESC""",
                (rs, i) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3)), memberId);
    }

    public List<Person> sent(long memberId) {
        return jdbc().query("""
                SELECT m.id, m.nickname, m.friend_code FROM friend_request r JOIN member m ON m.id = r.to_member
                 WHERE r.from_member = ? ORDER BY r.created_at DESC""",
                (rs, i) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3)), memberId);
    }

    /**
     * 친구 목록 + 순위 (R4). 기간 안에 장소가 확정된 모임 중 나와 친구가 둘 다 (회원 참여자 또는 방장)인 모임 수.
     * 많이 만난 순, 같으면 닉네임 순.
     */
    public List<Friend> friends(long memberId, Instant from, Instant to, LocalDate today) {
        return jdbc().query("""
                WITH f AS (
                    SELECT CASE WHEN member_low = ? THEN member_high ELSE member_low END AS fid
                      FROM friendship WHERE member_low = ? OR member_high = ?),
                mine AS (
                    SELECT m.id, m.owner_member_id, m.confirmed_at, %s AS day FROM meeting m
                     WHERE m.confirmed_at IS NOT NULL
                       AND (m.owner_member_id = ? OR EXISTS (
                            SELECT 1 FROM participant p WHERE p.meeting_id = m.id AND p.member_id = ?)))
                SELECT mb.id, mb.nickname, mb.friend_code, s.met, s.last_met
                  FROM f JOIN member mb ON mb.id = f.fid
                  CROSS JOIN LATERAL (
                       SELECT count(*) FILTER (WHERE x.confirmed_at >= ? AND x.confirmed_at < ?) AS met,
                              max(x.day) FILTER (WHERE x.day <= ?) AS last_met
                         FROM mine x WHERE x.owner_member_id = f.fid OR EXISTS (
                              SELECT 1 FROM participant p WHERE p.meeting_id = x.id AND p.member_id = f.fid)) s
                 ORDER BY s.met DESC, mb.nickname, mb.id""".formatted(DAY),
                (rs, i) -> new Friend(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getObject(5, LocalDate.class)),
                memberId, memberId, memberId, memberId, memberId, Timestamp.from(from), Timestamp.from(to), today);
    }

    /** 약속 날짜. 시간을 정하지 않은 모임은 장소를 확정한 날 (한국 시간). */
    private static final String DAY = "COALESCE(m.time_date, (m.confirmed_at AT TIME ZONE 'Asia/Seoul')::date)";

    /** 나와 친구가 둘 다 (회원 참여자 또는 방장)인 확정 모임, 최근 날짜부터. */
    public List<Shared> sharedMeetings(long me, long friend, int limit) {
        return jdbc().query("""
                SELECT m.id, m.title, m.subpurpose_code, %s AS day, m.time_start_min, m.confirmed_station_name, l.share_token
                  FROM meeting m
                  LEFT JOIN member_meeting_link l ON l.meeting_id = m.id AND l.member_id = ?
                 WHERE m.confirmed_at IS NOT NULL
                   AND (m.owner_member_id = ? OR EXISTS (
                        SELECT 1 FROM participant p WHERE p.meeting_id = m.id AND p.member_id = ?))
                   AND (m.owner_member_id = ? OR EXISTS (
                        SELECT 1 FROM participant p WHERE p.meeting_id = m.id AND p.member_id = ?))
                 ORDER BY day DESC, m.time_start_min DESC NULLS LAST, m.id DESC LIMIT ?""".formatted(DAY),
                (rs, i) -> new Shared(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class),
                        rs.getObject(5) == null ? null : rs.getInt(5), rs.getString(6), rs.getString(7)),
                me, me, me, friend, friend, limit);
    }

    /** 모임 id → 나와 그 친구를 뺀 참여자 이름 (참여 순). 내 친구가 아닌 사람의 코드는 주지 않는다. */
    public Map<Long, List<Companion>> companions(List<Long> meetingIds, long me, long friend) {
        Map<Long, List<Companion>> out = new LinkedHashMap<>();
        if (meetingIds.isEmpty()) {
            return out;
        }
        jdbc().query("""
                SELECT p.meeting_id, p.nickname, mb.friend_code
                  FROM participant p
                  LEFT JOIN friendship fs ON fs.member_low = LEAST(p.member_id, ?) AND fs.member_high = GREATEST(p.member_id, ?)
                       AND p.member_id IS NOT NULL
                  LEFT JOIN member mb ON mb.id = p.member_id AND fs.member_low IS NOT NULL
                 WHERE p.meeting_id = ANY (?) AND (p.member_id IS NULL OR p.member_id NOT IN (?, ?))
                 ORDER BY p.id""",
                rs -> {
                    out.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new Companion(rs.getString(2), rs.getString(3)));
                }, me, me, meetingIds.toArray(Long[]::new), me, friend);
        return out;
    }

    // ------------------------------------------------------------ 즐겨찾기 (V19)

    public java.util.Set<Long> favorites(long owner) {
        return new java.util.HashSet<>(jdbc().queryForList("SELECT friend_member FROM friend_favorite WHERE owner_member = ?",
                Long.class, owner));
    }

    public void setFavorite(long owner, long friend, boolean on) {
        if (on) {
            jdbc().update("INSERT INTO friend_favorite (owner_member, friend_member) VALUES (?, ?) ON CONFLICT DO NOTHING", owner, friend);
        } else {
            jdbc().update("DELETE FROM friend_favorite WHERE owner_member = ? AND friend_member = ?", owner, friend);
        }
    }

    // ------------------------------------------------------------ 그룹 (R3)

    public List<Group> groups(long owner) {
        return jdbc().query("""
                SELECT g.id, g.name, (SELECT count(*) FROM friend_group_member gm WHERE gm.group_id = g.id)
                  FROM friend_group g WHERE g.owner_member = ? ORDER BY g.created_at, g.id""",
                (rs, i) -> new Group(rs.getLong(1), rs.getString(2), rs.getInt(3)), owner);
    }

    /** 친구 id → 내 그룹 id 들. */
    public Map<Long, List<Long>> memberships(long owner) {
        Map<Long, List<Long>> out = new LinkedHashMap<>();
        jdbc().query("""
                SELECT gm.friend_member, gm.group_id FROM friend_group_member gm JOIN friend_group g ON g.id = gm.group_id
                 WHERE g.owner_member = ? ORDER BY g.created_at, g.id""",
                rs -> {
                    out.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getLong(2));
                }, owner);
        return out;
    }

    /**
     * 상한 안에서 그룹을 만든다. 회원 행을 잠가 같은 회원의 동시 추가가 상한을 넘지 않게 한다.
     *
     * @return 새 id, 상한이면 빈 값
     * @throws DuplicateKeyException 같은 이름이 있으면
     */
    public Optional<Long> addGroupWithinLimit(long owner, String name, int limit) {
        jdbc().queryForList("SELECT id FROM member WHERE id = ? FOR UPDATE", Long.class, owner);
        Integer n = jdbc().queryForObject("SELECT count(*) FROM friend_group WHERE owner_member = ?", Integer.class, owner);
        if (n != null && n >= limit) {
            return Optional.empty();
        }
        return Optional.ofNullable(jdbc().queryForObject(
                "INSERT INTO friend_group (owner_member, name) VALUES (?, ?) RETURNING id", Long.class, owner, name));
    }

    /** @throws DuplicateKeyException 같은 이름이 있으면 */
    public boolean renameGroup(long owner, long id, String name) {
        return jdbc().update("UPDATE friend_group SET name = ? WHERE id = ? AND owner_member = ?", name, id, owner) == 1;
    }

    public boolean deleteGroup(long owner, long id) {
        return jdbc().update("DELETE FROM friend_group WHERE id = ? AND owner_member = ?", id, owner) == 1;
    }

    public int ownedGroupCount(long owner, List<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        Integer n = jdbc().queryForObject("SELECT count(*) FROM friend_group WHERE owner_member = ? AND id = ANY (?)",
                Integer.class, owner, ids.toArray(Long[]::new));
        return n == null ? 0 : n;
    }

    /** 친구가 들어 있는 내 그룹을 ids 로 바꾼다 (ids 는 내 그룹임을 확인한 뒤). */
    public void setGroups(long owner, long friend, List<Long> ids) {
        jdbc().update("""
                DELETE FROM friend_group_member gm USING friend_group g
                 WHERE gm.group_id = g.id AND g.owner_member = ? AND gm.friend_member = ?""", owner, friend);
        for (Long id : ids) {
            jdbc().update("INSERT INTO friend_group_member (group_id, friend_member) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    id, friend);
        }
    }

    /** 그룹에 든 친구를 friends 로 바꾼다 (내 그룹 · 내 친구임을 확인한 뒤). */
    public void setMembers(long groupId, List<Long> friends) {
        jdbc().update("DELETE FROM friend_group_member WHERE group_id = ?", groupId);
        for (Long id : friends) {
            jdbc().update("INSERT INTO friend_group_member (group_id, friend_member) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    groupId, id);
        }
    }

    // ------------------------------------------------------------ 초대 (R5)

    /** 초대를 남기고, 초대받은 회원의 내 모임에서 열 수 있게 공유 토큰을 보관한다. */
    public void invite(long meetingId, long memberId, long invitedBy, String shareToken) {
        jdbc().update("INSERT INTO meeting_invite (meeting_id, member_id, invited_by) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                meetingId, memberId, invitedBy);
        jdbc().update("""
                INSERT INTO member_meeting_link (member_id, meeting_id, share_token) VALUES (?, ?, ?)
                ON CONFLICT (member_id, meeting_id) DO NOTHING""", memberId, meetingId, shareToken);
    }
}
