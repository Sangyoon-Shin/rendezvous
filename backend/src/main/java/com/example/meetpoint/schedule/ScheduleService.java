package com.example.meetpoint.schedule;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.Actor;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.meeting.MeetingRepository;
import com.example.meetpoint.meeting.MeetingRepository.Meeting;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.meeting.MeetingService;
import com.example.meetpoint.schedule.Availability.Day;
import com.example.meetpoint.schedule.Availability.Range;
import com.example.meetpoint.schedule.ScheduleCalculator.Person;
import com.example.meetpoint.schedule.ScheduleDtos.ApplyResult;
import com.example.meetpoint.schedule.ScheduleDtos.AttendanceAnswer;
import com.example.meetpoint.schedule.ScheduleDtos.AttendanceView;
import com.example.meetpoint.schedule.ScheduleDtos.AvailabilityRequest;
import com.example.meetpoint.schedule.ScheduleDtos.BlockView;
import com.example.meetpoint.schedule.ScheduleDtos.ConfirmTimeRequest;
import com.example.meetpoint.schedule.ScheduleDtos.Confirmation;
import com.example.meetpoint.schedule.ScheduleDtos.DayInput;
import com.example.meetpoint.schedule.ScheduleDtos.DayView;
import com.example.meetpoint.schedule.ScheduleDtos.GridDay;
import com.example.meetpoint.schedule.ScheduleDtos.GridView;
import com.example.meetpoint.schedule.ScheduleDtos.Named;
import com.example.meetpoint.schedule.ScheduleDtos.PersonView;
import com.example.meetpoint.schedule.ScheduleDtos.RangeView;
import com.example.meetpoint.schedule.ScheduleDtos.ScheduleView;
import com.example.meetpoint.schedule.ScheduleDtos.SlotView;
import com.example.meetpoint.schedule.ScheduleDtos.TimeView;
import com.example.meetpoint.schedule.ScheduleDtos.UpdateScheduleRequest;
import com.example.meetpoint.schedule.ScheduleRepository.Answer;
import com.example.meetpoint.schedule.ScheduleRepository.Mode;
import com.example.meetpoint.schedule.ScheduleRepository.State;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 모임 시간 조율 (specs/003-schedule). 권한은 MeetingService 의 방장 · 본인 규칙을 그대로 쓴다 (research R1).
 * 응답이 지워지는 변경과 안 되는 사람이 있는 확정은 confirm 없이 오면 저장하지 않고 확인 내용을 돌려준다 (research R7).
 * 로그에는 모임 · 참여자 id 와 개수만 남기고 시간 내용은 남기지 않는다 (FR-034).
 */
@Service
public class ScheduleService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleService.class);

    private final MeetingService meetings;
    private final MeetingRepository meetingRepo;
    private final ScheduleRepository repo;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ScheduleService(MeetingService meetings, MeetingRepository meetingRepo, ScheduleRepository repo,
                           RateLimiter rateLimiter) {
        this(meetings, meetingRepo, repo, rateLimiter, Clock.systemUTC());
    }

    ScheduleService(MeetingService meetings, MeetingRepository meetingRepo, ScheduleRepository repo,
                    RateLimiter rateLimiter, Clock clock) {
        this.meetings = meetings;
        this.meetingRepo = meetingRepo;
        this.repo = repo;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    // ------------------------------------------------------------ 보기

    public ScheduleView view(String shareToken, Actor actor) {
        Meeting m = meetings.meeting(shareToken);
        return view(m.id(), meetings.myParticipantId(m, actor));
    }

    // ------------------------------------------------------------ 방식 · 후보 · 방장 시간 (방장, contracts 3)

    public ApplyResult update(String shareToken, Actor actor, UpdateScheduleRequest req, String clientIp) {
        Meeting m = meetings.meeting(shareToken);
        meetings.requireHost(m, actor);
        limit(clientIp);
        State s = repo.state(m.id());
        if (s.mode() == Mode.POLL && s.confirmed()) {
            throw new BusinessException(ErrorCode.CONFLICT, "확정된 시간을 먼저 취소해 주세요.");
        }
        List<Answer> answers = repo.answers(m.id());
        LocalDate today = ScheduleRules.today(clock);
        boolean confirm = Boolean.TRUE.equals(req.confirm());

        if (req.mode() == Mode.POLL) {
            List<LocalDate> kept = s.mode() == Mode.POLL ? s.candidates() : List.of();
            List<LocalDate> dates = new ArrayList<>(ScheduleRules.candidates(req.candidateDates(), today, kept));
            // 방장이 정하기 → 함께 정하기: 방장이 정했던 날짜를 후보로 넣는다 (Edge Cases)
            if (s.mode() == Mode.HOST && s.date() != null && !s.date().isBefore(today) && !dates.contains(s.date())
                    && dates.size() < ScheduleRules.MAX_CANDIDATES) {
                dates.add(s.date());
                dates.sort(null);
            }
            Set<LocalDate> removed = new HashSet<>(kept);
            dates.forEach(removed::remove);
            int dropped = s.mode() == Mode.POLL ? droppedAnswers(answers, removed) : attendanceCount(answers);
            if (dropped > 0 && !confirm) {
                return ApplyResult.needConfirm(new Confirmation("DROP_RESPONSES", dropped, List.of()));
            }
            repo.save(m.id(), new State(Mode.POLL, List.copyOf(dates), null, null, null, null));
            if (s.mode() == Mode.POLL) {
                removeDates(answers, removed);
            } else {
                repo.clearAttendance(m.id());
                repo.clearAvailability(m.id());
            }
            log.info("schedule mode=POLL meeting={} dates={} dropped={}", m.id(), dates.size(), dropped);
        } else {
            ScheduleRules.Time t = ScheduleRules.time(req.time(), today, s.mode() == Mode.HOST ? s.date() : null);
            boolean sameTime = s.mode() == Mode.HOST && t.date().equals(s.date()) && Objects.equals(t.start(), s.start())
                    && Objects.equals(t.end(), s.end());
            int dropped = s.mode() == Mode.POLL ? respondedCount(answers) : sameTime ? 0 : attendanceCount(answers);
            if (dropped > 0 && !confirm) {
                return ApplyResult.needConfirm(new Confirmation("DROP_RESPONSES", dropped, List.of()));
            }
            if (!sameTime) {
                repo.save(m.id(), new State(Mode.HOST, List.of(), t.date(), t.start(), t.end(), clock.instant()));
                repo.clearAttendance(m.id());   // 방장이 시간을 바꾸면 표시 초기화 (FR-028)
                repo.clearAvailability(m.id());
            }
            log.info("schedule mode=HOST meeting={} dropped={}", m.id(), dropped);
        }
        return ApplyResult.applied(view(m.id(), meetings.myParticipantId(m, actor)));
    }

    // ------------------------------------------------------------ 가능 시간 (본인 · 방장이 넣은 참여자, contracts 4)

    public ScheduleView saveAvailability(long participantId, Actor actor, AvailabilityRequest req, String clientIp) {
        Participant p = meetings.editable(participantId, actor);
        limit(clientIp);
        State s = repo.state(p.meetingId());
        if (s.mode() != Mode.POLL) {
            throw new BusinessException(ErrorCode.CONFLICT, "참여자와 함께 시간을 정하는 모임이 아니에요.");
        }
        if (s.confirmed()) {
            throw new BusinessException(ErrorCode.CONFLICT, "시간이 확정돼서 바꿀 수 없어요. 방장이 확정을 취소하면 다시 고칠 수 있어요.");
        }
        if (openDates(s).isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, "후보 날짜가 지났어요. 방장이 새 날짜를 고를 수 있어요.");
        }
        Map<LocalDate, Day> days = Availability.normalize(parse(req.days()), s.candidates());
        repo.saveAvailability(p.id(), Availability.toJson(days), clock.instant());
        log.info("schedule availability meeting={} participant={} dates={} ranges={}", p.meetingId(), p.id(),
                days.size(), days.values().stream().mapToInt(d -> d.ranges().size()).sum());
        return view(p.meetingId(), myParticipantId(p.meetingId(), actor));
    }

    // ------------------------------------------------------------ 확정 · 취소 (방장, contracts 5)

    public ApplyResult confirmTime(String shareToken, Actor actor, ConfirmTimeRequest req, String clientIp) {
        Meeting m = meetings.meeting(shareToken);
        meetings.requireHost(m, actor);
        limit(clientIp);
        State s = repo.state(m.id());
        if (s.mode() != Mode.POLL) {
            throw new BusinessException(ErrorCode.CONFLICT, "참여자와 함께 시간을 정하는 모임에서만 확정할 수 있어요.");
        }
        if (s.confirmed()) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 시간을 확정했어요. 바꾸려면 먼저 취소해 주세요.");
        }
        LocalDate date = Availability.parseDate(req.date());
        if (!s.candidates().contains(date)) {
            throw Availability.invalid("후보 날짜 중에서 골라 주세요.");
        }
        int start = Availability.parseTime(req.start());
        int end = Availability.parseTime(req.end());
        Availability.checkRange(start, end);
        List<Answer> answers = repo.answers(m.id());
        List<Long> cannot = ScheduleCalculator.unavailable(date, start, end, people(answers));
        if (!cannot.isEmpty() && !Boolean.TRUE.equals(req.confirm())) {
            List<String> names = answers.stream().filter(a -> cannot.contains(a.participantId()))
                    .map(Answer::nickname).toList();
            return ApplyResult.needConfirm(new Confirmation("UNAVAILABLE", 0, names));
        }
        repo.save(m.id(), new State(Mode.POLL, s.candidates(), date, start, end, clock.instant()));
        log.info("schedule confirmed meeting={} unavailable={}", m.id(), cannot.size());
        return ApplyResult.applied(view(m.id(), meetings.myParticipantId(m, actor)));
    }

    /** 확정 취소: 응답 수정이 다시 열린다. 장소 추천 · 투표 · 장소 확정은 그대로 (FR-024). */
    public ScheduleView unconfirmTime(String shareToken, Actor actor, String clientIp) {
        Meeting m = meetings.meeting(shareToken);
        meetings.requireHost(m, actor);
        limit(clientIp);
        State s = repo.state(m.id());
        if (s.mode() != Mode.POLL) {
            throw new BusinessException(ErrorCode.CONFLICT, "참여자와 함께 시간을 정하는 모임에서만 취소할 수 있어요.");
        }
        repo.save(m.id(), new State(Mode.POLL, s.candidates(), null, null, null, null));
        return view(m.id(), meetings.myParticipantId(m, actor));
    }

    // ------------------------------------------------------------ 참석 표시 (HOST, contracts 6)

    public ScheduleView saveAttendance(long participantId, Actor actor, AttendanceAnswer answer, String clientIp) {
        Participant p = meetings.editable(participantId, actor);
        limit(clientIp);
        if (repo.state(p.meetingId()).mode() != Mode.HOST) {
            throw new BusinessException(ErrorCode.CONFLICT, "방장이 시간을 정한 모임에서만 표시할 수 있어요.");
        }
        repo.saveAttendance(p.id(), answer.name(), clock.instant());
        return view(p.meetingId(), myParticipantId(p.meetingId(), actor));
    }

    // ------------------------------------------------------------ 다른 기능이 읽는 값 (FR-032, W-7.2 · W-8)

    /** 모임의 방식 · 후보 · 확정 시간. */
    public State stateOf(long meetingId) {
        return repo.state(meetingId);
    }

    /** 참여자의 가능 시간 (응답 안 했으면 null). */
    public Map<LocalDate, Day> availabilityOf(long participantId) {
        return repo.availability(participantId).map(Availability::fromJson).orElse(null);
    }

    // ------------------------------------------------------------ 내부

    ScheduleView view(long meetingId, Long me) {
        State s = repo.state(meetingId);
        if (s.mode() == null) {
            return new ScheduleView(null, List.of(), null, false, List.of(), me, null, null, List.of(), List.of(), null);
        }
        List<Answer> answers = repo.answers(meetingId);
        TimeView time = !s.confirmed() ? null : new TimeView(s.date().toString(), Availability.formatTime(s.start()),
                Availability.formatTime(s.end()), s.confirmedAt());
        List<String> dates = s.candidates().stream().map(LocalDate::toString).toList();
        if (s.mode() == Mode.HOST) {
            List<PersonView> ps = answers.stream().map(a -> new PersonView(a.participantId(), a.nickname(),
                    a.attendance() != null)).toList();
            String mine = answers.stream().filter(a -> Objects.equals(a.participantId(), me)).map(Answer::attendance)
                    .filter(Objects::nonNull).findFirst().orElse(null);
            AttendanceView att = new AttendanceView(named(answers, "YES"), named(answers, "NO"), named(answers, null),
                    mine == null ? null : AttendanceAnswer.valueOf(mine));
            return new ScheduleView(Mode.HOST, dates, time, false, ps, me, null, null, List.of(), List.of(), att);
        }
        List<Person> people = people(answers);
        ScheduleCalculator.Result res = ScheduleCalculator.compute(s.candidates(), people);
        List<PersonView> ps = answers.stream().map(a -> new PersonView(a.participantId(), a.nickname(),
                a.availabilityJson() != null)).toList();
        Map<String, DayView> mine = people.stream().filter(p -> Objects.equals(p.id(), me) && p.days() != null)
                .findFirst().map(p -> dayViews(p.days())).orElse(null);
        List<GridDay> grid = res.days().stream().map(d -> new GridDay(d.date().toString(), d.slots().stream()
                .map(x -> new SlotView(Availability.formatTime(x.start()), x.available(), x.unavailable(), x.noResponse()))
                .toList())).toList();
        return new ScheduleView(Mode.POLL, dates, time, !s.confirmed() && !openDates(s).isEmpty(), ps, me, mine,
                new GridView(Availability.formatTime(res.rangeStart()), Availability.formatTime(res.rangeEnd()),
                        Availability.SLOT_MINUTES, grid), blocks(res.allAvailable()), blocks(res.best()), null);
    }

    private Long myParticipantId(long meetingId, Actor actor) {
        return meetingRepo.meetingById(meetingId).map(m -> meetings.myParticipantId(m, actor)).orElse(null);
    }

    private List<LocalDate> openDates(State s) {
        LocalDate today = ScheduleRules.today(clock);
        return s.candidates().stream().filter(d -> !d.isBefore(today)).toList();
    }

    private void limit(String clientIp) {
        if (clientIp != null) {
            rateLimiter.check(RateLimiter.Action.SCHEDULE_WRITE, clientIp);
        }
    }

    private static List<Person> people(List<Answer> answers) {
        return answers.stream().map(a -> new Person(a.participantId(), Availability.fromJson(a.availabilityJson())))
                .toList();
    }

    /** 지울 날짜에 들어 있는 응답 수 (참여자 × 날짜). */
    private static int droppedAnswers(List<Answer> answers, Set<LocalDate> removed) {
        if (removed.isEmpty()) {
            return 0;
        }
        int n = 0;
        for (Answer a : answers) {
            Map<LocalDate, Day> days = Availability.fromJson(a.availabilityJson());
            if (days != null) {
                n += (int) days.keySet().stream().filter(removed::contains).count();
            }
        }
        return n;
    }

    private void removeDates(List<Answer> answers, Set<LocalDate> removed) {
        if (removed.isEmpty()) {
            return;
        }
        for (Answer a : answers) {
            Map<LocalDate, Day> days = Availability.fromJson(a.availabilityJson());
            if (days == null || days.keySet().stream().noneMatch(removed::contains)) {
                continue;
            }
            Map<LocalDate, Day> left = new TreeMap<>(days);
            left.keySet().removeAll(removed);
            // 남은 날짜가 없으면 "응답 안 함"으로 되돌린다
            repo.saveAvailability(a.participantId(), left.isEmpty() ? null : Availability.toJson(left), clock.instant());
        }
    }

    private static int respondedCount(List<Answer> answers) {
        return (int) answers.stream().filter(a -> a.availabilityJson() != null).count();
    }

    private static int attendanceCount(List<Answer> answers) {
        return (int) answers.stream().filter(a -> a.attendance() != null).count();
    }

    private static List<Named> named(List<Answer> answers, String attendance) {
        return answers.stream().filter(a -> Objects.equals(a.attendance(), attendance))
                .map(a -> new Named(a.participantId(), a.nickname())).toList();
    }

    private static Map<LocalDate, Day> parse(Map<String, DayInput> in) {
        if (in == null) {
            throw Availability.invalid("응답이 비어 있어요.");
        }
        Map<LocalDate, Day> out = new LinkedHashMap<>();
        for (var e : in.entrySet()) {
            DayInput d = e.getValue();
            if (d == null || d.type() == null) {
                throw Availability.invalid("날짜마다 종일 가능 · 안 됨 · 시간 중 하나를 골라 주세요.");
            }
            List<Range> ranges = d.ranges() == null ? List.of() : d.ranges().stream()
                    .map(r -> new Range(Availability.parseTime(r.start()), Availability.parseTime(r.end()))).toList();
            out.put(Availability.parseDate(e.getKey()), new Day(d.type(), ranges));
        }
        return out;
    }

    private static Map<String, DayView> dayViews(Map<LocalDate, Day> days) {
        Map<String, DayView> out = new LinkedHashMap<>();
        days.forEach((date, d) -> out.put(date.toString(), new DayView(d.kind(), d.ranges().stream()
                .map(r -> new RangeView(Availability.formatTime(r.start()), Availability.formatTime(r.end()))).toList())));
        return out;
    }

    private static List<BlockView> blocks(List<ScheduleCalculator.Block> blocks) {
        return blocks.stream().map(b -> new BlockView(b.date().toString(), Availability.formatTime(b.start()),
                Availability.formatTime(b.end()), b.count(), b.available())).toList();
    }

}
