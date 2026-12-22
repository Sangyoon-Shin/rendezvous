package com.example.meetpoint.meeting;

import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.recommendation.WalkCourses;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.CustomPurpose;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * meeting / participant / participant_location (Flyway V5). 원본 좌표는 {@link #locations} 로만 읽히고
 * 추천 계산에만 넘어간다 (명세서 15.2). 토큰은 해시로만 다룬다.
 */
@Repository
public class MeetingRepository {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public MeetingRepository(ObjectProvider<DataSource> dataSource, ObjectProvider<PlatformTransactionManager> txManager) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
        PlatformTransactionManager tm = txManager.getIfAvailable();
        this.tx = tm == null ? null : new TransactionTemplate(tm);
    }

    /**
     * @param customPurpose 직접 입력 목적의 해석 결과 (D-40, 없으면 null). 원문은 저장하지 않는다
     * @param ownerMemberId 방장 회원 (001-member). null 이면 예전 방식 모임 — 주최자 토큰으로 관리한다
     */
    public record Meeting(long id, String title, String subpurposeCode, Instant createdAt, Instant expiresAt,
                          CustomPurpose customPurpose, Long ownerMemberId) {

        public Meeting(long id, String title, String subpurposeCode, Instant createdAt, Instant expiresAt,
                       CustomPurpose customPurpose) {
            this(id, title, subpurposeCode, createdAt, expiresAt, customPurpose, null);
        }
    }

    /**
     * @param shareRoute  다른 참여자에게 이동 경로 공개 동의 (D-35)
     * @param addedByHost 주최자가 직접 추가한 참여자 (본인 토큰 없음, 주최자가 고치고 뺀다 — D-56)
     * @param memberId    회원으로 참여했으면 그 회원 (001-member), 비회원 참여는 null
     */
    public record Participant(long id, long meetingId, String nickname, String displayLocation, String preference,
                              int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, int version,
                              boolean hasLocation, boolean shareRoute, boolean addedByHost, Long memberId) {

        public Participant(long id, long meetingId, String nickname, String displayLocation, String preference,
                           int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, int version,
                           boolean hasLocation, boolean shareRoute, boolean addedByHost) {
            this(id, meetingId, nickname, displayLocation, preference, maxTravelMinutes, maxTransfers,
                    maxWalkingMinutes, version, hasLocation, shareRoute, addedByHost, null);
        }

        public Participant(long id, long meetingId, String nickname, String displayLocation, String preference,
                           int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, int version,
                           boolean hasLocation) {
            this(id, meetingId, nickname, displayLocation, preference, maxTravelMinutes, maxTransfers,
                    maxWalkingMinutes, version, hasLocation, false, false);
        }

        public Participant(long id, long meetingId, String nickname, String displayLocation, String preference,
                           int maxTravelMinutes, Integer maxTransfers, Integer maxWalkingMinutes, int version,
                           boolean hasLocation, boolean shareRoute) {
            this(id, meetingId, nickname, displayLocation, preference, maxTravelMinutes, maxTransfers,
                    maxWalkingMinutes, version, hasLocation, shareRoute, false);
        }
    }

    /** 서버 전용 원본 좌표. */
    public record Location(double lat, double lng, int version) {
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 모임 기능을 쓸 수 없습니다 (nodb 프로필).");
        }
        return jdbc;
    }

    // ------------------------------------------------------------ 모임

    public long createMeeting(String shareHash, String hostHash, String title, String subpurposeCode, Instant expiresAt) {
        return createMeeting(shareHash, hostHash, title, subpurposeCode, null, expiresAt);
    }

    public long createMeeting(String shareHash, String hostHash, String title, String subpurposeCode,
                              CustomPurpose custom, Instant expiresAt) {
        return createMeeting(shareHash, hostHash, title, subpurposeCode, custom, expiresAt, null);
    }

    /** @param ownerMemberId 방장 회원 (001-member, 예전 방식이면 null) */
    public long createMeeting(String shareHash, String hostHash, String title, String subpurposeCode,
                              CustomPurpose custom, Instant expiresAt, Long ownerMemberId) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc().update(con -> {
            var ps = con.prepareStatement("""
                    INSERT INTO meeting (share_token_hash, host_token_hash, title, subpurpose_code, expires_at,
                        custom_theme_code, custom_keyword, custom_source, owner_member_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", new String[] {"id"});
            ps.setString(1, shareHash);
            ps.setString(2, hostHash);
            ps.setString(3, title);
            ps.setString(4, subpurposeCode);
            ps.setTimestamp(5, Timestamp.from(expiresAt));
            ps.setString(6, custom == null ? null : custom.themeCode());
            ps.setString(7, custom == null ? null : custom.keyword());
            ps.setString(8, custom == null ? null : custom.source());
            ps.setObject(9, ownerMemberId);
            return ps;
        }, key);
        return key.getKey().longValue();
    }

    public Optional<Meeting> meetingByShareHash(String shareHash) {
        return jdbc().query("SELECT id, title, subpurpose_code, created_at, expires_at, custom_theme_code, custom_keyword, custom_source, owner_member_id FROM meeting WHERE share_token_hash = ?",
                (rs, i) -> meeting(rs), shareHash).stream().findFirst();
    }

    public Optional<Meeting> meetingById(long id) {
        return jdbc().query("SELECT id, title, subpurpose_code, created_at, expires_at, custom_theme_code, custom_keyword, custom_source, owner_member_id FROM meeting WHERE id = ?",
                (rs, i) -> meeting(rs), id).stream().findFirst();
    }

    public boolean isHost(long meetingId, String hostHash) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM meeting WHERE id = ? AND host_token_hash = ?",
                Integer.class, meetingId, hostHash);
        return n != null && n > 0;
    }

    public boolean shareMatches(long meetingId, String shareHash) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM meeting WHERE id = ? AND share_token_hash = ?",
                Integer.class, meetingId, shareHash);
        return n != null && n > 0;
    }

    public void updateMeeting(long id, String title, String subpurposeCode) {
        jdbc().update("""
                UPDATE meeting SET title = COALESCE(?, title), subpurpose_code = COALESCE(?, subpurpose_code),
                    updated_at = now() WHERE id = ?""", title, subpurposeCode, id);
    }

    /** 직접 입력 목적 해석을 바꾼다 (null 이면 지운다, D-40). */
    public void updateCustomPurpose(long id, CustomPurpose custom) {
        jdbc().update("""
                UPDATE meeting SET custom_theme_code = ?, custom_keyword = ?, custom_source = ?, updated_at = now()
                WHERE id = ?""", custom == null ? null : custom.themeCode(), custom == null ? null : custom.keyword(),
                custom == null ? null : custom.source(), id);
    }

    /** 모임 삭제: 참여자·원본 좌표·추천 기록까지 함께 (ON DELETE CASCADE). */
    public void deleteMeeting(long id) {
        jdbc().update("DELETE FROM meeting WHERE id = ?", id);
    }

    private static Meeting meeting(ResultSet rs) throws SQLException {
        String source = rs.getString(8);
        CustomPurpose custom = source == null ? null : new CustomPurpose(rs.getString(6), rs.getString(7), source);
        return new Meeting(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(),
                rs.getTimestamp(5).toInstant(), custom, (Long) rs.getObject(9, Long.class));
    }

    // ------------------------------------------------------------ 참여자

    private static final String PARTICIPANT_COLUMNS = """
            p.id, p.meeting_id, p.nickname, p.display_location, p.preference, p.max_travel_minutes, p.max_transfers,
            p.max_walking_minutes, p.version, (l.participant_id IS NOT NULL), p.share_route, p.added_by_host,
            p.member_id""";

    public List<Participant> participants(long meetingId) {
        return jdbc().query("SELECT " + PARTICIPANT_COLUMNS + """
                 FROM participant p LEFT JOIN participant_location l ON l.participant_id = p.id
                WHERE p.meeting_id = ? ORDER BY p.created_at, p.id""", (rs, i) -> participant(rs), meetingId);
    }

    public Optional<Participant> participantByTokenHash(String tokenHash) {
        return jdbc().query("SELECT " + PARTICIPANT_COLUMNS + """
                 FROM participant p LEFT JOIN participant_location l ON l.participant_id = p.id
                WHERE p.token_hash = ?""", (rs, i) -> participant(rs), tokenHash).stream().findFirst();
    }

    public Optional<Participant> participantById(long id) {
        return jdbc().query("SELECT " + PARTICIPANT_COLUMNS + """
                 FROM participant p LEFT JOIN participant_location l ON l.participant_id = p.id
                WHERE p.id = ?""", (rs, i) -> participant(rs), id).stream().findFirst();
    }

    private static Participant participant(ResultSet rs) throws SQLException {
        return new Participant(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getInt(6), (Integer) rs.getObject(7), (Integer) rs.getObject(8), rs.getInt(9), rs.getBoolean(10),
                rs.getBoolean(11), rs.getBoolean(12), rs.getObject(13, Long.class));
    }

    /** 이 모임에서 회원의 참여자 (001-member, 한 회원은 한 모임에 하나). */
    public Optional<Participant> participantByMember(long meetingId, long memberId) {
        return jdbc().query("SELECT " + PARTICIPANT_COLUMNS + """
                 FROM participant p LEFT JOIN participant_location l ON l.participant_id = p.id
                WHERE p.meeting_id = ? AND p.member_id = ?""", (rs, i) -> participant(rs), meetingId, memberId)
                .stream().findFirst();
    }

    // ------------------------------------------------------------ 방장 제안 (W-7, V15)

    /** 참여자의 모임 전체 요청을 방장 제안으로 남긴다. 같은 제안이 이미 있으면 그대로 (false). 원문은 받지 않는다. */
    public boolean addSuggestion(long participantId, String kind, String value, String label) {
        return jdbc().update("""
                INSERT INTO participant_suggestion (participant_id, kind, value, label) VALUES (?, ?, ?, ?)
                ON CONFLICT (participant_id, kind, value) DO NOTHING""", participantId, kind, value, label) > 0;
    }

    public List<ConditionDtos.SuggestionView> suggestions(long meetingId) {
        return jdbc().query("""
                SELECT s.id, p.nickname, s.kind, s.value, s.label
                  FROM participant_suggestion s JOIN participant p ON p.id = s.participant_id
                 WHERE p.meeting_id = ? ORDER BY s.created_at, s.id""",
                (rs, i) -> new ConditionDtos.SuggestionView(rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5)), meetingId);
    }

    /** 이 모임의 제안만 지운다. */
    public boolean deleteSuggestion(long meetingId, long suggestionId) {
        return jdbc().update("""
                DELETE FROM participant_suggestion s USING participant p
                 WHERE s.id = ? AND s.participant_id = p.id AND p.meeting_id = ?""", suggestionId, meetingId) > 0;
    }

    /** 회원의 내 모임 목록용으로 공유 토큰을 보관한다 (001-member research R11, V14). 이미 있으면 그대로. */
    public void linkMemberMeeting(long memberId, long meetingId, String shareToken) {
        jdbc().update("""
                INSERT INTO member_meeting_link (member_id, meeting_id, share_token) VALUES (?, ?, ?)
                ON CONFLICT (member_id, meeting_id) DO NOTHING""", memberId, meetingId, shareToken);
    }

    /** 비회원 참여를 회원에 연결한다 (001-member, 이 브라우저의 참여 가져오기). 이미 다른 회원이면 바꾸지 않는다. */
    public boolean linkParticipantToMember(long participantId, long memberId) {
        return jdbc().update("""
                UPDATE participant SET member_id = ?, updated_at = now()
                WHERE id = ? AND (member_id IS NULL OR member_id = ?)""", memberId, participantId, memberId) > 0;
    }

    public int countParticipants(long meetingId) {
        Integer n = jdbc().queryForObject("SELECT count(*) FROM participant WHERE meeting_id = ?", Integer.class, meetingId);
        return n == null ? 0 : n;
    }

    public boolean nicknameTaken(long meetingId, String nickname, Long exceptParticipantId) {
        Integer n = jdbc().queryForObject("""
                SELECT count(*) FROM participant WHERE meeting_id = ? AND nickname = ? AND id <> COALESCE(?, -1)""",
                Integer.class, meetingId, nickname, exceptParticipantId);
        return n != null && n > 0;
    }

    /** 참여자와 원본 좌표를 한 트랜잭션으로. */
    public long addParticipant(long meetingId, String tokenHash, String nickname, String displayLocation,
                               String preference, int maxTravel, Integer maxTransfers, Integer maxWalking,
                               double lat, double lng, Instant deleteAfter) {
        return addParticipant(meetingId, tokenHash, nickname, displayLocation, preference, maxTravel, maxTransfers,
                maxWalking, false, lat, lng, deleteAfter, false);
    }

    public long addParticipant(long meetingId, String tokenHash, String nickname, String displayLocation,
                               String preference, int maxTravel, Integer maxTransfers, Integer maxWalking,
                               boolean shareRoute, double lat, double lng, Instant deleteAfter, boolean addedByHost) {
        return addParticipant(meetingId, tokenHash, nickname, displayLocation, preference, maxTravel, maxTransfers,
                maxWalking, shareRoute, lat, lng, deleteAfter, addedByHost, null);
    }

    /** @param memberId 회원 참여면 그 회원 (001-member), 아니면 null */
    public long addParticipant(long meetingId, String tokenHash, String nickname, String displayLocation,
                               String preference, int maxTravel, Integer maxTransfers, Integer maxWalking,
                               boolean shareRoute, double lat, double lng, Instant deleteAfter, boolean addedByHost,
                               Long memberId) {
        return tx.execute(s -> {
            // 동시에 참여해도 정원을 넘지 않게 모임 줄을 잠그고 다시 센다 (서비스의 앞선 확인은 빠른 거절용)
            jdbc().queryForList("SELECT id FROM meeting WHERE id = ? FOR UPDATE", Long.class, meetingId);
            if (countParticipants(meetingId) >= MeetingService.MAX_PARTICIPANTS) {
                throw new BusinessException(ErrorCode.CONFLICT, "참여자는 " + MeetingService.MAX_PARTICIPANTS + "명까지예요.");
            }
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            jdbc().update(con -> {
                var ps = con.prepareStatement("""
                        INSERT INTO participant (meeting_id, token_hash, nickname, display_location, preference,
                            max_travel_minutes, max_transfers, max_walking_minutes, share_route, added_by_host, member_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", new String[] {"id"});
                ps.setLong(1, meetingId);
                ps.setString(2, tokenHash);
                ps.setString(3, nickname);
                ps.setString(4, displayLocation);
                ps.setString(5, preference);
                ps.setInt(6, maxTravel);
                ps.setObject(7, maxTransfers);
                ps.setObject(8, maxWalking);
                ps.setBoolean(9, shareRoute);
                ps.setBoolean(10, addedByHost);
                ps.setObject(11, memberId);
                return ps;
            }, key);
            long id = key.getKey().longValue();
            jdbc().update("""
                    INSERT INTO participant_location (participant_id, point, delete_after)
                    VALUES (?, ST_SetSRID(ST_MakePoint(?, ?), 4326), ?)""", id, lng, lat, Timestamp.from(deleteAfter));
            return id;
        });
    }

    /**
     * 참여자 정보 수정. null 인 값은 그대로 둔다. 제한값을 지우려면 clear* 로 명시.
     * 위치가 오면 좌표를 바꾸고 location_version 을 올린다. 어떤 변경이든 version 을 올린다 (stale 판정).
     */
    public void updateParticipant(long id, String nickname, String displayLocation, String preference,
                                  Integer maxTravel, Integer maxTransfers, boolean clearTransfers,
                                  Integer maxWalking, boolean clearWalking, Double lat, Double lng, Instant deleteAfter) {
        tx.executeWithoutResult(s -> {
            jdbc().update("""
                    UPDATE participant SET nickname = COALESCE(?, nickname),
                        display_location = COALESCE(?, display_location), preference = COALESCE(?, preference),
                        max_travel_minutes = COALESCE(?, max_travel_minutes),
                        max_transfers = CASE WHEN ? THEN NULL ELSE COALESCE(?, max_transfers) END,
                        max_walking_minutes = CASE WHEN ? THEN NULL ELSE COALESCE(?, max_walking_minutes) END,
                        version = version + 1, updated_at = now()
                    WHERE id = ?""", nickname, displayLocation, preference, maxTravel, clearTransfers, maxTransfers,
                    clearWalking, maxWalking, id);
            if (lat != null && lng != null) {
                jdbc().update("""
                        INSERT INTO participant_location (participant_id, point, delete_after)
                        VALUES (?, ST_SetSRID(ST_MakePoint(?, ?), 4326), ?)
                        ON CONFLICT (participant_id) DO UPDATE SET point = EXCLUDED.point,
                            location_version = participant_location.location_version + 1,
                            delete_after = EXCLUDED.delete_after""", id, lng, lat, Timestamp.from(deleteAfter));
            }
        });
    }

    /** 경로 공개 동의만 바꾼다. 추천 입력이 아니므로 version 을 올리지 않는다 (D-35). */
    public void updateShareRoute(long id, boolean shareRoute) {
        jdbc().update("UPDATE participant SET share_route = ?, updated_at = now() WHERE id = ?", shareRoute, id);
    }

    /** 참여자 삭제: 원본 좌표도 즉시 (명세서 15.2). */
    public void deleteParticipant(long id) {
        jdbc().update("DELETE FROM participant WHERE id = ?", id);
    }

    /** 추천 계산용 원본 좌표 (서버 전용). participant id → 좌표 */
    public Map<Long, Location> locations(long meetingId) {
        Map<Long, Location> out = new HashMap<>();
        jdbc().query("""
                SELECT l.participant_id, ST_Y(l.point), ST_X(l.point), l.location_version
                FROM participant_location l JOIN participant p ON p.id = l.participant_id WHERE p.meeting_id = ?""",
                rs -> {
                    out.put(rs.getLong(1), new Location(rs.getDouble(2), rs.getDouble(3), rs.getInt(4)));
                }, meetingId);
        return out;
    }

    /** 보관 기간이 지난 원본 좌표 삭제 (명세서 15.2 "14일 뒤 배치로 삭제"). 지운 개수. */
    public int purgeExpiredLocations(Instant now) {
        return jdbc == null ? 0 : jdbc.update("DELETE FROM participant_location WHERE delete_after < ?", Timestamp.from(now));
    }

    // ------------------------------------------------------------ 추천

    /** 모임의 가장 최근 추천 작업 id (DB 기록 기준). */
    public Optional<String> latestRecommendationId(long meetingId) {
        return jdbc().queryForList("""
                SELECT id FROM recommendation WHERE meeting_id = ? ORDER BY created_at DESC LIMIT 1""",
                String.class, meetingId).stream().findFirst();
    }

    /** 추천 작업이 속한 모임 (없으면 빈 값 — 프로토타입 작업). */
    public Optional<Long> meetingOfRecommendation(String recommendationId) {
        return jdbc().queryForList("SELECT meeting_id FROM recommendation WHERE id = ? AND meeting_id IS NOT NULL",
                Long.class, recommendationId).stream().findFirst();
    }

    // ------------------------------------------------------------ 투표·확정 (Flyway V11, D-54)

    /** 투표 한 표: 누가 어느 후보에. */
    public record Vote(long participantId, String nickname, String stationGroupId) {
    }

    /** 주최자가 확정한 곳. 역 이름은 확정 시점 값 (역 데이터를 다시 적재해도 유지). */
    public record Confirmation(String stationGroupId, String stationName, String recommendationId, Instant confirmedAt) {
    }

    /**
     * 그 추천의 결과 카드에 나온 후보면 카드와 같은 역 이름(D-66), 아니면 빈 값.
     * 결과 카드는 추천이 끝날 때 recommendation_candidate 에 display_rank 와 함께 기록된다 (D-28).
     */
    public Optional<String> displayedCandidateName(String recommendationId, String stationGroupId) {
        return jdbc().query("""
                SELECT g.name, ? = ANY(c.benefit_codes) AS walk_course
                FROM recommendation_candidate c JOIN station_group g ON g.id = c.station_group_id
                WHERE c.recommendation_id = ? AND c.station_group_id = ? AND
                    (c.display_rank IS NOT NULL OR c.nearby_rank IS NOT NULL OR c.balanced_rank IS NOT NULL)""",
                (rs, row) -> rs.getBoolean("walk_course") ? WalkCourses.meetingPoint(stationGroupId, rs.getString("name"))
                        : StationDataRepository.displayName(rs.getString("name")), WalkCourses.EVIDENCE_CODE, recommendationId, stationGroupId).stream().findFirst();
    }

    /** 참여자의 표를 넣거나 다른 후보로 바꾼다. */
    public void upsertVote(String recommendationId, long participantId, String stationGroupId, Instant now) {
        jdbc().update("""
                INSERT INTO meeting_vote (recommendation_id, participant_id, station_group_id, voted_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (recommendation_id, participant_id)
                DO UPDATE SET station_group_id = EXCLUDED.station_group_id, voted_at = EXCLUDED.voted_at""",
                recommendationId, participantId, stationGroupId, Timestamp.from(now));
    }

    public void deleteVote(String recommendationId, long participantId) {
        jdbc().update("DELETE FROM meeting_vote WHERE recommendation_id = ? AND participant_id = ?",
                recommendationId, participantId);
    }

    /** 그 추천에 대한 표 (참여자 이름 순). 나간 참여자의 표는 participant 삭제와 함께 지워진다. */
    public List<Vote> votes(String recommendationId) {
        return jdbc().query("""
                SELECT v.participant_id, p.nickname, v.station_group_id
                FROM meeting_vote v JOIN participant p ON p.id = v.participant_id
                WHERE v.recommendation_id = ? ORDER BY p.nickname""",
                (rs, i) -> new Vote(rs.getLong(1), rs.getString(2), rs.getString(3)), recommendationId);
    }

    public void confirm(long meetingId, String stationGroupId, String stationName, String recommendationId, Instant now) {
        jdbc().update("""
                UPDATE meeting SET confirmed_station_group_id = ?, confirmed_station_name = ?,
                    confirmed_recommendation_id = ?, confirmed_at = ?, updated_at = now()
                WHERE id = ?""", stationGroupId, stationName, recommendationId, Timestamp.from(now), meetingId);
    }

    public void clearConfirmation(long meetingId) {
        jdbc().update("""
                UPDATE meeting SET confirmed_station_group_id = NULL, confirmed_station_name = NULL,
                    confirmed_recommendation_id = NULL, confirmed_at = NULL, updated_at = now()
                WHERE id = ?""", meetingId);
    }

    public Optional<Confirmation> confirmation(long meetingId) {
        return jdbc().query("""
                SELECT confirmed_station_group_id, confirmed_station_name, confirmed_recommendation_id, confirmed_at
                FROM meeting WHERE id = ? AND confirmed_station_group_id IS NOT NULL""",
                (rs, i) -> new Confirmation(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant()), meetingId).stream().findFirst();
    }

    /**
     * 추천 기록 입력 스냅샷의 참여자 id → version (확정 뒤 참여자 변경 판정용).
     * 스냅샷에 참여자 칸이 없는 옛 기록이면 빈 Optional.
     */
    public Optional<Map<Long, Integer>> snapshotParticipantVersions(String recommendationId) {
        Map<Long, Integer> out = new HashMap<>();
        jdbc().query("""
                SELECT (p->>'participantId')::bigint, COALESCE((p->>'version')::int, -1)
                FROM recommendation r, jsonb_array_elements(r.input_snapshot->'participants') p
                WHERE r.id = ? AND jsonb_typeof(r.input_snapshot->'participants') = 'array'
                  AND p->>'participantId' IS NOT NULL""",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(rs.getLong(1), rs.getInt(2)),
                recommendationId);
        return out.isEmpty() ? Optional.empty() : Optional.of(out);
    }

    /** 추천 작업 상태 (투표는 끝난 결과에만). */
    public Optional<String> recommendationStatus(String recommendationId) {
        return jdbc().queryForList("SELECT status FROM recommendation WHERE id = ?", String.class, recommendationId)
                .stream().findFirst();
    }
}
