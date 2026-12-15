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
import com.example.meetpoint.meeting.ConditionDtos.Change;
import com.example.meetpoint.meeting.ConditionDtos.Patch;
import com.example.meetpoint.meeting.ConditionDtos.Preview;
import com.example.meetpoint.meeting.ConditionDtos.Suggestion;
import com.example.meetpoint.meeting.MeetingDtos.UpdateParticipantRequest;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.transit.preference.TransitPreference;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * "더 하고 싶은 말" (W-7 1단계, specs/005-nl-conditions): 미리보기 → 확인 → 저장.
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

    public ConditionService(MeetingService meetings, MeetingRepository repo, StationDataRepository stations,
                            ConditionAgent agent, RateLimiter rateLimiter, CustomPurposeDictionary dictionary) {
        this.meetings = meetings;
        this.repo = repo;
        this.stations = stations;
        this.agent = agent;
        this.rateLimiter = rateLimiter;
        this.dictionary = dictionary;
    }

    public Preview preview(long participantId, Actor actor, String text, String clientIp) {
        Participant me = meetings.requireSelf(participantId, actor);
        rateLimiter.check(RateLimiter.Action.NL_CONDITIONS, clientIp);
        String clean = clean(text);
        if (clean.isEmpty() || !agent.available()) {
            return unavailable();
        }
        StationData data = stations.get();
        ConditionTools tools = new ConditionTools(me.maxTravelMinutes(), me.maxTransfers(), me.maxWalkingMinutes(),
                me.preference(), data);
        Optional<ConditionAgent.Result> result = agent.interpret(clean, tools);
        if (result.isEmpty()) {
            return unavailable();
        }
        ConditionAgent.ConditionPatch raw = result.get().patch();
        return checked(me, data, raw.maxTravelMinutes(), raw.maxTransfers(), raw.clearMaxTransfers(),
                raw.maxWalkingMinutes(), raw.clearMaxWalkingMinutes(), raw.preference(), raw.excludeStationIds(),
                raw.purposeHint(), raw.notApplied(), result.get().run().tools());
    }

    /** 확인 후 저장. 미리보기 값을 그대로 받아도 다시 검증해, 못 쓰는 값이 있으면 저장하지 않는다. */
    public ApplyResult apply(long participantId, Actor actor, Patch patch) {
        Participant me = meetings.requireSelf(participantId, actor);
        Preview checked = checked(me, stations.get(), patch.maxTravelMinutes(), patch.maxTransfers(),
                patch.clearMaxTransfers(), patch.maxWalkingMinutes(), patch.clearMaxWalkingMinutes(), patch.preference(),
                patch.excludeStationIds(), patch.purposeHint(), List.of(), List.of());
        if (!checked.notApplied().isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, checked.notApplied().getFirst());
        }
        Patch p = checked.patch();
        MeetingDtos.ParticipantView view = null;
        if (!checked.changes().isEmpty()) {
            view = meetings.updateParticipant(participantId, actor, new UpdateParticipantRequest(null, null, null,
                    p.maxTravelMinutes(), p.maxTransfers(), p.clearMaxTransfers(), p.maxWalkingMinutes(),
                    p.clearMaxWalkingMinutes(), p.preference() == null ? null : TransitPreference.valueOf(p.preference())));
        }
        int added = 0;
        for (Suggestion s : checked.suggestions()) {
            added += repo.addSuggestion(me.id(), s.kind(), s.value(), s.label()) ? 1 : 0;
        }
        return new ApplyResult(view, added);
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
        if (Boolean.TRUE.equals(clearTransfers)) {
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
        if (Boolean.TRUE.equals(clearWalking)) {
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
