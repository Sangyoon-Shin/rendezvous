package com.example.meetpoint.departure;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.Actor;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.departure.DepartureCalculator.Result;
import com.example.meetpoint.departure.DepartureDtos.DepartureRow;
import com.example.meetpoint.departure.DepartureDtos.DeparturesView;
import com.example.meetpoint.departure.DepartureDtos.HomeByView;
import com.example.meetpoint.departure.TravelTimes.Lookup;
import com.example.meetpoint.departure.TravelTimes.Status;
import com.example.meetpoint.departure.TravelTimes.Travel;
import com.example.meetpoint.meeting.MeetingRepository;
import com.example.meetpoint.meeting.MeetingRepository.Confirmation;
import com.example.meetpoint.meeting.MeetingRepository.Meeting;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.meeting.MeetingService;
import com.example.meetpoint.schedule.ScheduleRepository;
import com.example.meetpoint.schedule.ScheduleRepository.Answer;
import com.example.meetpoint.schedule.ScheduleRepository.Mode;
import com.example.meetpoint.schedule.ScheduleRepository.State;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 귀가 마감 · 출발 · 귀가 시각 (specs/006-departure-time). 권한은 MeetingService 의 규칙을 그대로 쓴다.
 * 계산 값과 이동 시간은 저장하지 않는다. 로그에는 id 와 개수만, 귀가 마감 값은 남기지 않는다.
 */
@Service
public class DepartureService {

    private static final Logger log = LoggerFactory.getLogger(DepartureService.class);
    static final int SLOT = 30;
    static final int MAX_HOME_BY = 23 * 60 + 30;

    private final MeetingService meetings;
    private final MeetingRepository meetingRepo;
    private final ScheduleRepository schedules;
    private final DepartureRepository repo;
    private final TravelTimes travelTimes;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    @Autowired
    public DepartureService(MeetingService meetings, MeetingRepository meetingRepo, ScheduleRepository schedules,
                            DepartureRepository repo, TravelTimes travelTimes, RateLimiter rateLimiter) {
        this(meetings, meetingRepo, schedules, repo, travelTimes, rateLimiter, Clock.systemUTC());
    }

    DepartureService(MeetingService meetings, MeetingRepository meetingRepo, ScheduleRepository schedules,
                     DepartureRepository repo, TravelTimes travelTimes, RateLimiter rateLimiter, Clock clock) {
        this.meetings = meetings;
        this.meetingRepo = meetingRepo;
        this.schedules = schedules;
        this.repo = repo;
        this.travelTimes = travelTimes;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    // ------------------------------------------------------------ 귀가 마감 (contracts 1, 6)

    /** 화면 요청: "HH:mm" 또는 null. */
    public HomeByView saveHomeBy(long participantId, Actor actor, String homeBy, String clientIp) {
        return saveHomeBy(participantId, actor, parse(homeBy), clientIp);
    }

    /** W-7.2 자연어 조건도 이 메서드로 저장한다 (같은 권한 · 검증 · 요청 제한). */
    public HomeByView saveHomeBy(long participantId, Actor actor, Integer minutes, String clientIp) {
        Participant p = meetings.editable(participantId, actor);
        rateLimiter.check(RateLimiter.Action.HOME_BY_WRITE, clientIp);
        if (minutes != null && (minutes < 0 || minutes > MAX_HOME_BY || minutes % SLOT != 0)) {
            throw invalid();
        }
        repo.saveHomeBy(p.id(), minutes, clock.instant());
        log.info("departure home-by meeting={} participant={} set={}", p.meetingId(), p.id(), minutes != null);
        return new HomeByView(p.id(), minutes == null ? null : DepartureCalculator.hhmm(minutes));
    }

    static Integer parse(String hhmm) {
        if (hhmm == null || hhmm.isBlank()) {
            return null;
        }
        String[] p = hhmm.strip().split(":");
        try {
            int h = Integer.parseInt(p[0]);
            int m = Integer.parseInt(p[1]);
            if (p.length != 2 || h < 0 || h > 23 || m < 0 || m > 59) {
                throw invalid();
            }
            return h * 60 + m;
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_INPUT, "귀가 마감은 30분 단위로 골라 주세요.");
    }

    // ------------------------------------------------------------ 모임 출발 · 귀가 (contracts 2)

    public DeparturesView departures(String shareToken, Actor actor, String clientIp) {
        Meeting m = meetings.meeting(shareToken);
        Long me = meetings.myParticipantId(m, actor);
        if (me == null && !meetings.isHost(m, actor)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "모임에 참여한 사람만 볼 수 있어요.");
        }
        Map<Long, Integer> homeBy = repo.homeBys(m.id());
        Map<Long, String> homeByText = new LinkedHashMap<>();
        homeBy.forEach((id, v) -> homeByText.put(id, v == null ? null : DepartureCalculator.hhmm(v)));
        State s = schedules.state(m.id());
        if (!s.confirmed()) {
            return new DeparturesView(false, "NO_TIME", homeByText, null, null, null, null, null, null);
        }
        Optional<Confirmation> place = meetingRepo.confirmation(m.id());
        if (place.isEmpty()) {
            return new DeparturesView(false, "NO_PLACE", homeByText, s.date().toString(),
                    DepartureCalculator.hhmm(s.start()), DepartureCalculator.hhmm(s.end()), null, null, null);
        }
        Confirmation c = place.get();
        List<Participant> people = meetingRepo.participants(m.id());
        Lookup lookup = travelTimes.lookup(m.id(), c.recommendationId(), c.stationGroupId(), c.stationName(), people,
                meetingRepo.locations(m.id()),
                () -> rateLimiter.check(RateLimiter.Action.DEPARTURE_ROUTE, clientIp));
        Map<Long, String> attendance = s.mode() == Mode.HOST
                ? schedules.answers(m.id()).stream().filter(a -> a.attendance() != null)
                        .collect(Collectors.toMap(Answer::participantId, Answer::attendance))
                : Map.of();
        List<DepartureRow> rows = new ArrayList<>();
        for (Participant p : people) {
            rows.add(row(p, me, lookup.byParticipant().get(p.id()), homeBy.get(p.id()), s, attendance.get(p.id())));
        }
        rows.sort(Comparator.comparing((DepartureRow r) -> !r.me()));   // 본인 먼저, 나머지는 참여 순 (안정 정렬)
        return new DeparturesView(true, null, homeByText, s.date().toString(), DepartureCalculator.hhmm(s.start()),
                DepartureCalculator.hhmm(s.end()), c.stationName(), lookup.source().name(), rows);
    }

    private static DepartureRow row(Participant p, Long me, Travel t, Integer homeBy, State s, String attendance) {
        boolean mine = me != null && me == p.id();
        String by = homeBy == null ? null : DepartureCalculator.hhmm(homeBy);
        if (t == null || t.status() != Status.OK) {
            String status = t == null ? Status.ROUTE_FAILED.name() : t.status().name();
            return new DepartureRow(p.id(), p.nickname(), mine, status, null, null, null, null, by, null, null, null,
                    null, attendance);
        }
        Result r = DepartureCalculator.compute(s.start(), s.end(), t.minutes(), homeBy);
        return new DepartureRow(p.id(), p.nickname(), mine, Status.OK.name(), t.minutes(), t.estimated() ? true : null,
                DepartureCalculator.clock(r.leaveBy()), DepartureCalculator.clock(r.homeArrival()), by,
                r.homeStatus().name(), r.lateMinutes(),
                r.leaveVenueBy() == null ? null : DepartureCalculator.clock(r.leaveVenueBy()),
                r.deadlineBeforeEnd() ? true : null, attendance);
    }
}
