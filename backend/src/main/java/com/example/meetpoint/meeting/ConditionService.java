package com.example.meetpoint.meeting;

import com.example.meetpoint.ai.ConditionAgent;
import com.example.meetpoint.ai.ConditionTools;
import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.Actor;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.meeting.ConditionDtos.ApplyResult;
import com.example.meetpoint.departure.DepartureRepository;
import com.example.meetpoint.departure.DepartureService;
import com.example.meetpoint.meeting.ConditionDtos.Change;
import com.example.meetpoint.meeting.ConditionDtos.DayPatch;
import com.example.meetpoint.meeting.ConditionDtos.Patch;
import com.example.meetpoint.meeting.ConditionDtos.RangePatch;
import com.example.meetpoint.meeting.ConditionDtos.Preview;
import com.example.meetpoint.meeting.ConditionDtos.Suggestion;
import com.example.meetpoint.meeting.MeetingDtos.UpdateParticipantRequest;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.schedule.Availability;
import com.example.meetpoint.schedule.Availability.Day;
import com.example.meetpoint.schedule.Availability.Kind;
import com.example.meetpoint.schedule.Availability.Range;
import com.example.meetpoint.schedule.ScheduleDtos.AvailabilityRequest;
import com.example.meetpoint.schedule.ScheduleDtos.DayInput;
import com.example.meetpoint.schedule.ScheduleDtos.RangeInput;
import com.example.meetpoint.schedule.ScheduleRepository.Mode;
import com.example.meetpoint.schedule.ScheduleRepository.State;
import com.example.meetpoint.schedule.ScheduleRules;
import com.example.meetpoint.schedule.ScheduleService;
import com.example.meetpoint.transit.preference.TransitPreference;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * "더 하고 싶은 말" (W-7 1단계 specs/005-nl-conditions, 2단계 specs/005-nl-conditions-2): 미리보기 → 확인 → 저장.
 * 2단계의 가능 시간 · 귀가 마감은 W-5 · W-8 서비스 메서드로 저장해 화면과 같은 권한 · 검증 · 요청 제한을 거친다.
 *
 * <ul>
 *   <li>본인 참여자만 (회원 또는 참여자 토큰, MeetingService 의 본인 판단).</li>
 *   <li>AI 답은 여기서 범위 · 존재를 검증하고, 못 쓰는 값은 "반영 못한 말"로 옮긴다 (헌법 V). 저장 때 다시 검증한다.</li>
 *   <li>본인 조건은 기존 참여자 수정 경로로, 모임 전체 요청(제외 역 · 목적)은 방장 제안으로만 저장한다.</li>
 *   <li>원문은 저장 · 기록 · 응답하지 않는다 (상윤 결정 2026-12-11).</li>
 * </ul>
 */
@Service
public class ConditionService {

    static final int MAX_TEXT = 200;
    private static final int MAX_NOTES = 5;
    private static final int MAX_NOTE_LENGTH = 60;

    private final MeetingService meetings;
    private final MeetingRepository repo;
    private final StationDataRepository stations;
    private final ConditionAgent agent;
    private final RateLimiter rateLimiter;
    private final CustomPurposeDictionary dictionary;
    private final ScheduleService schedules;
    private final DepartureService departures;
    private final DepartureRepository homeBys;
    private final Clock clock;

    @Autowired
    public ConditionService(MeetingService meetings, MeetingRepository repo, StationDataRepository stations,
                            ConditionAgent agent, RateLimiter rateLimiter, CustomPurposeDictionary dictionary,
                            ScheduleService schedules, DepartureService departures, DepartureRepository homeBys) {
        this(meetings, repo, stations, agent, rateLimiter, dictionary, schedules, departures, homeBys, Clock.systemUTC());
    }

    ConditionService(MeetingService meetings, MeetingRepository repo, StationDataRepository stations,
                     ConditionAgent agent, RateLimiter rateLimiter, CustomPurposeDictionary dictionary,
                     ScheduleService schedules, DepartureService departures, DepartureRepository homeBys, Clock clock) {
        this.meetings = meetings;
        this.repo = repo;
        this.stations = stations;
        this.agent = agent;
        this.rateLimiter = rateLimiter;
        this.dictionary = dictionary;
        this.schedules = schedules;
        this.departures = departures;
        this.homeBys = homeBys;
        this.clock = clock;
    }

    /**
     * 시간 검증 · 문맥에 쓰는 지금 상태 (W-7.2). 본인 값만 담는다.
     *
     * @param mine   내 가능 시간 (응답 안 했으면 빈 맵)
     * @param homeBy 내 귀가 마감 (분), 없으면 null
     */
    record TimeState(LocalDate today, State state, Map<LocalDate, Day> mine, Integer homeBy) {

        boolean pollOpen() {
            return state.mode() == Mode.POLL && !state.confirmed() && state.candidates().stream().anyMatch(d -> !d.isBefore(today));
        }

        ConditionTools.ScheduleContext context() {
            String time = !state.confirmed() ? null : ConditionTools.day(state.date()) + " "
                    + Availability.formatTime(state.start()) + "~" + Availability.formatTime(state.end());
            Map<LocalDate, String> mineText = new LinkedHashMap<>();
            mine.forEach((d, v) -> mineText.put(d, dayText(v)));
            return new ConditionTools.ScheduleContext(today, state.mode() == null ? null : state.mode().name(),
                    state.candidates(), time, mineText, homeBy == null ? null : Availability.formatTime(homeBy));
        }
    }

    /**
     * 시간 검증 결과 (W-7.2).
     *
     * @param days    저장할 날짜별 응답 (검증 · 30분 맞춤 · 합치기를 거친 값, 지금과 같은 날짜는 뺌)
     * @param homeBy  새 귀가 마감 (분), 바꾸지 않으면 null
     */
    record TimeCheck(Map<LocalDate, Day> days, Integer homeBy, boolean clearHomeBy, List<Change> changes,
                     List<String> notApplied) {
    }

    public Preview preview(long participantId, Actor actor, String text, String clientIp) {
        Participant me = meetings.requireSelf(participantId, actor);
        rateLimiter.check(RateLimiter.Action.NL_CONDITIONS, clientIp);
        String clean = clean(text);
        if (clean.isEmpty() || !agent.available()) {
            return unavailable();
        }
        StationData data = stations.get();
        TimeState time = time(me);
        ConditionTools tools = new ConditionTools(me.maxTravelMinutes(), me.maxTransfers(), me.maxWalkingMinutes(),
                me.preference(), data, time.context());
        Optional<ConditionAgent.Result> result = agent.interpret(clean, tools);
        if (result.isEmpty()) {
            return unavailable();
        }
        ConditionAgent.ConditionPatch raw = result.get().patch();
        Preview base = checked(me, data, raw.maxTravelMinutes(), raw.maxTransfers(), raw.clearMaxTransfers(),
                raw.maxWalkingMinutes(), raw.clearMaxWalkingMinutes(), raw.preference(), raw.excludeStationIds(),
                raw.purposeHint(), raw.notApplied(), result.get().run().tools());
        List<DayPatch> days = raw.availability() == null ? List.of() : raw.availability().stream()
                .filter(Objects::nonNull)
                .map(d -> new DayPatch(d.date(), d.type(), d.ranges() == null ? List.of() : d.ranges().stream()
                        .filter(Objects::nonNull).map(r -> new RangePatch(r.start(), r.end())).toList()))
                .toList();
        return withTime(base, checkTime(time, days, raw.homeBy(), raw.clearHomeBy()));
    }

    /**
     * 확인 후 저장. 미리보기 값을 그대로 받아도 다시 검증해, 못 쓰는 값이 있으면 아무것도 저장하지 않는다.
     * 저장 순서: 이동 조건 → 가능 시간 → 귀가 마감 → 방장 제안 (plan R5). 모두 검증한 뒤에 저장을 시작한다.
     */
    public ApplyResult apply(long participantId, Actor actor, Patch patch, String clientIp) {
        Participant me = meetings.requireSelf(participantId, actor);
        Preview checked = checked(me, stations.get(), patch.maxTravelMinutes(), patch.maxTransfers(),
                patch.clearMaxTransfers(), patch.maxWalkingMinutes(), patch.clearMaxWalkingMinutes(), patch.preference(),
                patch.excludeStationIds(), patch.purposeHint(), List.of(), List.of());
        boolean hasTime = (patch.availability() != null && !patch.availability().isEmpty()) || patch.homeBy() != null
                || Boolean.TRUE.equals(patch.clearHomeBy());
        TimeState state = hasTime ? time(me) : null;
        TimeCheck time = hasTime ? checkTime(state, patch.availability(), patch.homeBy(), patch.clearHomeBy())
                : new TimeCheck(Map.of(), null, false, List.of(), List.of());
        if (!checked.notApplied().isEmpty() || !time.notApplied().isEmpty()) {
            String first = !checked.notApplied().isEmpty() ? checked.notApplied().getFirst() : time.notApplied().getFirst();
            throw new BusinessException(ErrorCode.INVALID_INPUT, first);
        }
        Patch p = checked.patch();
        MeetingDtos.ParticipantView view = null;
        if (!checked.changes().isEmpty()) {
            view = meetings.updateParticipant(participantId, actor, new UpdateParticipantRequest(null, null, null,
                    p.maxTravelMinutes(), p.maxTransfers(), p.clearMaxTransfers(), p.maxWalkingMinutes(),
                    p.clearMaxWalkingMinutes(), p.preference() == null ? null : TransitPreference.valueOf(p.preference())));
        }
        if (!time.days().isEmpty()) {
            // 말하지 않은 날짜는 지금 응답 그대로 (spec US1-2). 후보에서 빠진 날짜의 옛 응답은 넘기지 않는다
            Map<LocalDate, Day> merged = new TreeMap<>(state.mine());
            merged.putAll(time.days());
            merged.keySet().retainAll(state.state().candidates());
            schedules.saveAvailability(me.id(), actor, availabilityRequest(merged), clientIp);
        }
        boolean homeByChanged = time.homeBy() != null || time.clearHomeBy();
        if (homeByChanged) {
            departures.saveHomeBy(me.id(), actor, time.clearHomeBy() ? null : time.homeBy(), clientIp);
        }
        int added = 0;
        for (Suggestion s : checked.suggestions()) {
            added += repo.addSuggestion(me.id(), s.kind(), s.value(), s.label()) ? 1 : 0;
        }
        return new ApplyResult(view, added, time.days().size(), homeByChanged);
    }

    // ------------------------------------------------------------ 가능 시간 · 귀가 마감 (W-7.2)

    private TimeState time(Participant me) {
        Map<LocalDate, Day> mine = schedules.availabilityOf(me.id());
        return new TimeState(ScheduleRules.today(clock), schedules.stateOf(me.meetingId()), mine == null ? Map.of() : mine,
                homeBys.homeBys(me.meetingId()).get(me.id()));
    }

    /**
     * 가능 시간 · 귀가 마감 검증 (plan R3 · R4). 후보 날짜 · 함께 정하기 · 미확정일 때만 가능 시간을 받는다.
     * 30분 단위가 아니면 가능 시간은 말한 시간 안쪽으로(시작 올림 · 끝 내림), 귀가 마감은 이르게(내림) 맞춘다 (D-83).
     * 지금 값과 같으면 변경에서 뺀다. 못 쓰는 값은 notApplied 로.
     */
    TimeCheck checkTime(TimeState t, List<DayPatch> days, String homeBy, Boolean clearHomeBy) {
        List<Change> changes = new ArrayList<>();
        List<String> notApplied = new ArrayList<>();
        Map<LocalDate, Day> outDays = new TreeMap<>();
        if (days != null && !days.isEmpty()) {
            String closed = closedReason(t);
            if (closed != null) {
                notApplied.add(closed);
            } else {
                for (DayPatch d : days) {
                    LocalDate date = parseDate(d.date());
                    if (date == null || date.isBefore(t.today()) || !t.state().candidates().contains(date)) {
                        notApplied.add("후보 날짜가 아닌 날" + (date == null ? "" : "(" + label(date) + ")") + "은 넣지 못했어요.");
                        continue;
                    }
                    if (outDays.containsKey(date)) {
                        continue;
                    }
                    Day day = toDay(date, d, notApplied);
                    if (day != null && !day.equals(t.mine().get(date))) {
                        outDays.put(date, day);
                        changes.add(new Change("availability:" + date, "가능 시간 " + label(date),
                                t.mine().containsKey(date) ? dayText(t.mine().get(date)) : "응답 없음", dayText(day)));
                    }
                }
            }
        }
        Integer outHomeBy = null;
        boolean outClear = false;
        if (Boolean.TRUE.equals(clearHomeBy) && (homeBy == null || homeBy.isBlank())) {
            if (t.homeBy() != null) {
                outClear = true;
                changes.add(new Change("homeBy", "귀가 마감", Availability.formatTime(t.homeBy()), "없음"));
            }
        } else if (homeBy != null && !homeBy.isBlank()) {
            Integer m = minutes(homeBy);
            if (m == null || m >= Availability.DAY_MINUTES) {
                notApplied.add("귀가 마감 시각을 알아보지 못했어요.");
            } else {
                int floored = m - m % Availability.SLOT_MINUTES;
                if (!Objects.equals(floored, t.homeBy())) {
                    outHomeBy = floored;
                    changes.add(new Change("homeBy", "귀가 마감", t.homeBy() == null ? "없음" : Availability.formatTime(t.homeBy()),
                            Availability.formatTime(floored)));
                }
            }
        }
        return new TimeCheck(outDays, outHomeBy, outClear, List.copyOf(changes), List.copyOf(notApplied));
    }

    private static String closedReason(TimeState t) {
        State s = t.state();
        if (s.mode() == null) {
            return "이 모임은 시간을 정하지 않아서 가능 시간을 넣을 수 없어요.";
        }
        if (s.mode() == Mode.HOST) {
            return "방장이 시간을 정한 모임이라 가능 시간은 넣지 않아요. 시간 칸에서 괜찮아요 · 안 돼요를 골라 주세요.";
        }
        if (s.confirmed()) {
            return "시간이 확정돼서 가능 시간을 바꿀 수 없어요.";
        }
        return t.pollOpen() ? null : "후보 날짜가 지나서 가능 시간을 넣을 수 없어요.";
    }

    /** 한 날짜 응답으로 바꾼다. 못 쓰는 구간은 notApplied 에 적고 뺀다. 쓸 구간이 없으면 null. */
    private static Day toDay(LocalDate date, DayPatch d, List<String> notApplied) {
        Kind kind = parse(Kind.class, d.type());
        if (kind == null) {
            notApplied.add(label(date) + " 가능 시간을 알아보지 못했어요.");
            return null;
        }
        if (kind != Kind.RANGES) {
            return new Day(kind, List.of());
        }
        List<Range> ranges = new ArrayList<>();
        for (RangePatch r : d.ranges() == null ? List.<RangePatch>of() : d.ranges()) {
            Integer start = minutes(r.start());
            Integer end = minutes(r.end());
            if (start == null || end == null) {
                notApplied.add(label(date) + " 시간을 알아보지 못했어요.");
                continue;
            }
            int s = (start + Availability.SLOT_MINUTES - 1) / Availability.SLOT_MINUTES * Availability.SLOT_MINUTES;
            int e = end - end % Availability.SLOT_MINUTES;
            if (s >= e || e > Availability.DAY_MINUTES) {
                notApplied.add(label(date) + " " + r.start() + "~" + r.end() + "은 넣을 수 없는 시간이에요.");
                continue;
            }
            ranges.add(new Range(s, e));
        }
        if (ranges.isEmpty()) {
            return null;
        }
        List<Range> merged = Availability.merge(ranges);
        if (merged.size() > Availability.MAX_RANGES) {
            notApplied.add(label(date) + " 떨어진 시간은 하루 " + Availability.MAX_RANGES + "개까지 넣을 수 있어요.");
            return null;
        }
        return new Day(Kind.RANGES, merged);
    }

    private static AvailabilityRequest availabilityRequest(Map<LocalDate, Day> days) {
        Map<String, DayInput> out = new LinkedHashMap<>();
        days.forEach((d, v) -> out.put(d.toString(), new DayInput(v.kind(), v.ranges().stream()
                .map(r -> new RangeInput(Availability.formatTime(r.start()), Availability.formatTime(r.end()))).toList())));
        return new AvailabilityRequest(out);
    }

    private static Preview withTime(Preview base, TimeCheck time) {
        List<Change> changes = new ArrayList<>(base.changes());
        changes.addAll(time.changes());
        List<String> notApplied = new ArrayList<>(base.notApplied());
        notApplied.addAll(time.notApplied());
        Patch p = base.patch();
        List<DayPatch> days = time.days().entrySet().stream().map(e -> new DayPatch(e.getKey().toString(),
                e.getValue().kind().name(), e.getValue().ranges().stream().map(r -> new RangePatch(
                        Availability.formatTime(r.start()), Availability.formatTime(r.end()))).toList())).toList();
        Patch patch = new Patch(p.maxTravelMinutes(), p.maxTransfers(), p.clearMaxTransfers(), p.maxWalkingMinutes(),
                p.clearMaxWalkingMinutes(), p.preference(), p.excludeStationIds(), p.purposeHint(), days,
                time.homeBy() == null ? null : Availability.formatTime(time.homeBy()), time.clearHomeBy() ? Boolean.TRUE : null);
        return new Preview(base.source(), List.copyOf(changes), base.suggestions(), List.copyOf(notApplied), patch,
                base.tools());
    }

    /** "18:30" → 1110, "24:00" → 1440. 형식이 틀리면 null. */
    static Integer minutes(String hhmm) {
        if (hhmm == null || !hhmm.strip().matches("\\d{1,2}:\\d{2}")) {
            return null;
        }
        String[] p = hhmm.strip().split(":");
        int h = Integer.parseInt(p[0]);
        int m = Integer.parseInt(p[1]);
        if (m >= 60 || h > 24 || (h == 24 && m != 0)) {
            return null;
        }
        return h * 60 + m;
    }

    private static LocalDate parseDate(String s) {
        try {
            return s == null ? null : LocalDate.parse(s.strip());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** 2026-12-20 → "12/20(일)". */
    static String label(LocalDate d) {
        return d.getMonthValue() + "/" + d.getDayOfMonth() + ConditionTools.day(d).substring(10);
    }

    static String dayText(Day d) {
        return switch (d.kind()) {
            case ALL_DAY -> "종일 가능";
            case NONE -> "안 됨";
            case RANGES -> String.join(", ", d.ranges().stream()
                    .map(r -> Availability.formatTime(r.start()) + "~" + Availability.formatTime(r.end())).toList());
        };
    }

    /**
     * 범위 · 존재 검증 + 지금 조건과 비교. 지금 값과 같으면 변경에서 뺀다.
     * 못 쓰는 값은 patch 에서 빼고 notApplied 에 이유를 적는다.
     */
    Preview checked(Participant me, StationData data, Integer travel, Integer transfers, Boolean clearTransfers,
                    Integer walking, Boolean clearWalking, String preference, List<String> excludeIds,
                    String purposeHint, List<String> aiNotes, List<String> tools) {
        List<String> notApplied = new ArrayList<>();
        List<Change> changes = new ArrayList<>();
        List<Suggestion> suggestions = new ArrayList<>();

        Integer outTravel = null;
        if (travel != null) {
            if (travel < 10 || travel > 180) {
                notApplied.add("최대 이동 " + travel + "분은 쓸 수 있는 범위(10~180분) 밖이에요.");
            } else if (travel != me.maxTravelMinutes()) {
                outTravel = travel;
                changes.add(new Change("maxTravelMinutes", "최대 이동", me.maxTravelMinutes() + "분", travel + "분"));
            }
        }
        Integer outTransfers = null;
        boolean outClearTransfers = false;
        // 값과 "상관없음"이 함께 오면 값이 이긴다 (모델이 지금 상태를 다시 적으며 clear 를 켜는 경우, 2026-12-15 평가 세트)
        if (Boolean.TRUE.equals(clearTransfers) && transfers == null) {
            if (me.maxTransfers() != null) {
                outClearTransfers = true;
                changes.add(new Change("maxTransfers", "환승", transfersText(me.maxTransfers()), "상관없음"));
            }
        } else if (transfers != null) {
            if (transfers < 0 || transfers > 5) {
                notApplied.add("환승 " + transfers + "회는 쓸 수 있는 범위(0~5회) 밖이에요.");
            } else if (!transfers.equals(me.maxTransfers())) {
                outTransfers = transfers;
                changes.add(new Change("maxTransfers", "환승", transfersText(me.maxTransfers()), transfersText(transfers)));
            }
        }
        Integer outWalking = null;
        boolean outClearWalking = false;
        if (Boolean.TRUE.equals(clearWalking) && walking == null) {
            if (me.maxWalkingMinutes() != null) {
                outClearWalking = true;
                changes.add(new Change("maxWalkingMinutes", "도보", walkingText(me.maxWalkingMinutes()), "상관없음"));
            }
        } else if (walking != null) {
            if (walking < 0 || walking > 60) {
                notApplied.add("도보 " + walking + "분은 쓸 수 있는 범위(0~60분) 밖이에요.");
            } else if (!walking.equals(me.maxWalkingMinutes())) {
                outWalking = walking;
                changes.add(new Change("maxWalkingMinutes", "도보", walkingText(me.maxWalkingMinutes()), walkingText(walking)));
            }
        }
        String outPreference = null;
        if (preference != null && !preference.isBlank()) {
            TransitPreference pref = parse(TransitPreference.class, preference);
            if (pref == null) {
                notApplied.add("교통 선호를 알아보지 못했어요.");
            } else if (!pref.name().equals(me.preference())) {
                outPreference = pref.name();
                changes.add(new Change("preference", "교통 선호", prefLabel(me.preference()), pref.label()));
            }
        }
        List<String> outExclude = new ArrayList<>();
        for (String id : excludeIds == null ? List.<String>of() : new LinkedHashSet<>(excludeIds)) {
            StationArea area = id == null || data == null ? null : data.areas().get(id);
            if (area == null) {
                notApplied.add("빼 달라는 역을 찾지 못했어요.");
            } else {
                outExclude.add(area.id());
                suggestions.add(new Suggestion("EXCLUDE_STATION", area.id(), area.name()));
            }
        }
        String outPurpose = null;
        if (purposeHint != null && !purposeHint.isBlank()) {
            Subpurpose s = resolvePurpose(purposeHint);
            if (s == null) {
                notApplied.add("하고 싶은 일을 목적 목록에서 찾지 못했어요.");
            } else {
                outPurpose = s.name();
                suggestions.add(new Suggestion("PURPOSE", s.name(), s.label()));
            }
        }
        for (String note : aiNotes == null ? List.<String>of() : aiNotes) {
            if (note != null && !note.isBlank() && notApplied.size() < MAX_NOTES) {
                String n = note.strip().replaceAll("\\s+", " ");
                notApplied.add(n.length() > MAX_NOTE_LENGTH ? n.substring(0, MAX_NOTE_LENGTH) + "…" : n);
            }
        }
        Patch patch = new Patch(outTravel, outTransfers, outClearTransfers ? Boolean.TRUE : null, outWalking,
                outClearWalking ? Boolean.TRUE : null, outPreference, List.copyOf(outExclude), outPurpose);
        return new Preview("AI", List.copyOf(changes), List.copyOf(suggestions), List.copyOf(notApplied), patch,
                tools == null ? List.of() : List.copyOf(tools));
    }

    /**
     * 목적 코드로 바꾼다. 모델이 목적 코드 대신 업종 테마 코드(listPurposes 의 themes)나 이름을 줄 때가 있어
     * 테마는 그 기본 목적으로, 이름은 같은 이름의 목적으로 바꾼다. 그 밖은 null (반영 못한 말).
     */
    Subpurpose resolvePurpose(String hint) {
        String h = hint.strip();
        Subpurpose direct = parse(Subpurpose.class, h);
        if (direct != null) {
            return direct;
        }
        if (dictionary != null) {
            for (var t : dictionary.themes()) {
                if (t.code().equalsIgnoreCase(h) || t.label().equals(h)) {
                    return t.base();
                }
            }
        }
        for (Subpurpose p : Subpurpose.values()) {
            if (p.label().equals(h)) {
                return p;
            }
        }
        return null;
    }

    private static Preview unavailable() {
        return new Preview("UNAVAILABLE", List.of(), List.of(), List.of(),
                new Patch(null, null, null, null, null, null, List.of(), null), List.of());
    }

    static String clean(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replaceAll("\\p{Cntrl}", " ").strip().replaceAll("\\s+", " ");
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
    }

    private static String transfersText(Integer n) {
        return n == null ? "상관없음" : n == 0 ? "환승 없이" : n + "회까지";
    }

    private static String walkingText(Integer n) {
        return n == null ? "상관없음" : n + "분까지";
    }

    private static String prefLabel(String name) {
        TransitPreference p = parse(TransitPreference.class, name);
        return p == null ? Objects.toString(name, "최적") : p.label();
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name) {
        try {
            return name == null ? null : Enum.valueOf(type, name.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
