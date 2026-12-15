package com.example.meetpoint.schedule;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import java.sql.Array;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 시간 조율 칸 (Flyway V16, specs/003-schedule data-model.md). meeting · participant 에 붙은 칸만 읽고 쓴다.
 * 가능 시간 · 참석 표시를 바꿔도 participant.version 은 올리지 않는다 (추천 입력이 아님, research R2).
 */
@Repository
public class ScheduleRepository {

    private final JdbcTemplate jdbc;

    public ScheduleRepository(ObjectProvider<DataSource> dataSource) {
        DataSource ds = dataSource.getIfAvailable();
        this.jdbc = ds == null ? null : new JdbcTemplate(ds);
    }

    public enum Mode {
        /** 참여자와 함께 정하기 */
        POLL,
        /** 방장이 정하기 */
        HOST
    }

    /**
     * 모임 하나의 일정 상태.
     *
     * @param mode       null 이면 방식 없음 (이 기능 전 모임, FR-003)
     * @param candidates POLL 후보 날짜 (오름차순), 아니면 빈 목록
     * @param date       확정된 약속 날짜, 확정 전이면 null (start · end · confirmedAt 도 함께 null)
     */
    public record State(Mode mode, List<LocalDate> candidates, LocalDate date, Integer start, Integer end,
                        Instant confirmedAt) {

        public static final State NONE = new State(null, List.of(), null, null, null, null);

        public boolean confirmed() {
            return date != null;
        }

        /** 방식이 있는데 시간이 확정 전이면 장소 추천을 막는다 (FR-025). */
        public boolean blocksRecommendation() {
            return mode != null && date == null;
        }
    }

    /** 참여자 한 명의 응답 · 표시 (참여 순서). */
    public record Answer(long participantId, String nickname, String availabilityJson, String attendance) {
    }

    private JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "DB 가 구성되지 않아 모임 기능을 쓸 수 없습니다 (nodb 프로필).");
        }
        return jdbc;
    }

    public State state(long meetingId) {
        return jdbc().query("""
                SELECT schedule_mode, candidate_dates, time_date, time_start_min, time_end_min, time_confirmed_at
                  FROM meeting WHERE id = ?""", (rs, i) -> state(rs), meetingId).stream().findFirst().orElse(State.NONE);
    }

    private static State state(ResultSet rs) throws SQLException {
        String mode = rs.getString(1);
        List<LocalDate> dates = new ArrayList<>();
        Array arr = rs.getArray(2);
        if (arr != null) {
            for (Object o : (Object[]) arr.getArray()) {
                dates.add(((Date) o).toLocalDate());
            }
        }
        Date date = rs.getDate(3);
        Timestamp at = rs.getTimestamp(6);
        return new State(mode == null ? null : Mode.valueOf(mode), List.copyOf(dates),
                date == null ? null : date.toLocalDate(), rs.getObject(4, Integer.class), rs.getObject(5, Integer.class),
                at == null ? null : at.toInstant());
    }

    /** 방식 · 후보 · 확정 시간을 통째로 저장한다. */
    public void save(long meetingId, State s) {
        jdbc().update(con -> {
            var ps = con.prepareStatement("""
                    UPDATE meeting SET schedule_mode = ?, candidate_dates = ?, time_date = ?, time_start_min = ?,
                           time_end_min = ?, time_confirmed_at = ?
                     WHERE id = ?""");
            ps.setString(1, s.mode() == null ? null : s.mode().name());
            ps.setArray(2, s.candidates().isEmpty() ? null
                    : con.createArrayOf("date", s.candidates().stream().map(Date::valueOf).toArray()));
            ps.setObject(3, s.date() == null ? null : Date.valueOf(s.date()));
            ps.setObject(4, s.start());
            ps.setObject(5, s.end());
            ps.setTimestamp(6, s.confirmedAt() == null ? null : Timestamp.from(s.confirmedAt()));
            ps.setLong(7, meetingId);
            return ps;
        });
    }

    public List<Answer> answers(long meetingId) {
        return jdbc().query("""
                SELECT id, nickname, availability::text, attendance FROM participant
                 WHERE meeting_id = ? ORDER BY created_at, id""",
                (rs, i) -> new Answer(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)), meetingId);
    }

    public Optional<String> availability(long participantId) {
        return jdbc().query("SELECT availability::text FROM participant WHERE id = ?", (rs, i) -> rs.getString(1),
                participantId).stream().filter(Objects::nonNull).findFirst();   // 응답 안 한 참여자는 열이 NULL
    }

    /** @param json null 이면 "응답 안 함"으로 되돌린다 */
    public void saveAvailability(long participantId, String json, Instant at) {
        jdbc().update("UPDATE participant SET availability = ?::jsonb, availability_at = ? WHERE id = ?", json,
                json == null ? null : Timestamp.from(at), participantId);
    }

    public void clearAvailability(long meetingId) {
        jdbc().update("UPDATE participant SET availability = NULL, availability_at = NULL WHERE meeting_id = ?", meetingId);
    }

    public void saveAttendance(long participantId, String answer, Instant at) {
        jdbc().update("UPDATE participant SET attendance = ?, attendance_at = ? WHERE id = ?", answer,
                Timestamp.from(at), participantId);
    }

    public void clearAttendance(long meetingId) {
        jdbc().update("UPDATE participant SET attendance = NULL, attendance_at = NULL WHERE meeting_id = ?", meetingId);
    }
}
