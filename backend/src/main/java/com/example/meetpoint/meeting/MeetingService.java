package com.example.meetpoint.meeting;

import com.example.meetpoint.recommendation.WalkCourses;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.common.security.Tokens;
import com.example.meetpoint.meeting.MeetingDtos.CreateMeetingRequest;
import com.example.meetpoint.meeting.MeetingDtos.ConfirmedView;
import com.example.meetpoint.meeting.MeetingDtos.CreateMeetingResponse;
import com.example.meetpoint.meeting.MeetingDtos.Decision;
import com.example.meetpoint.meeting.MeetingDtos.JoinRequest;
import com.example.meetpoint.meeting.MeetingDtos.JoinResponse;
import com.example.meetpoint.meeting.MeetingDtos.MeetingView;
import com.example.meetpoint.meeting.MeetingDtos.CustomPurposeView;
import com.example.meetpoint.meeting.MeetingDtos.ParticipantView;
import com.example.meetpoint.meeting.MeetingDtos.PickRequest;
import com.example.meetpoint.meeting.MeetingDtos.Tally;
import com.example.meetpoint.meeting.MeetingDtos.UpdateMeetingRequest;
import com.example.meetpoint.meeting.MeetingDtos.UpdateParticipantRequest;
import com.example.meetpoint.meeting.MeetingRepository.Meeting;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.PurposeInterpreter;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.Origins;
import com.example.meetpoint.recommendation.RecommendationJobService;
import com.example.meetpoint.recommendation.RecommendationJobService.JobView;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.preference.TransitPreference;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 모임·참여자·모임 추천 (명세서 3.1, 15장, 18.1).
 *
 * <ul>
 *   <li>공유 토큰(링크 URL): 조회·참여·결과 조회. 주최자 토큰(Bearer): 추천 실행·모임 수정·삭제·참여자 강제 삭제.
 *       참여자 토큰(Bearer): 본인 수정·삭제·본인 경로 상세.</li>
 *   <li>원본 좌표는 participant_location 에만, 응답에는 "○○역 근처"만. 다른 사람의 경로 상세는 보여 주지 않는다.</li>
 * </ul>
 */
@Service
public class MeetingService {

    /** 원본 좌표 보관 기간 (15.2) [가설] */
    static final Duration LOCATION_RETENTION = Duration.ofDays(14);
    static final int MAX_PARTICIPANTS = 8;

    private final MeetingRepository repo;
    private final StationDataRepository stations;
    private final RecommendationJobService jobs;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    private final CustomPurposeDictionary dictionary;

    @org.springframework.beans.factory.annotation.Autowired
    public MeetingService(MeetingRepository repo, StationDataRepository stations, RecommendationJobService jobs,
                          RateLimiter rateLimiter, CustomPurposeDictionary dictionary) {
        this.repo = repo;
        this.stations = stations;
        this.jobs = jobs;
        this.rateLimiter = rateLimiter;
        this.dictionary = dictionary;
        this.clock = Clock.systemUTC();
    }

    public MeetingService(MeetingRepository repo, StationDataRepository stations, RecommendationJobService jobs,
                          RateLimiter rateLimiter) {
        this(repo, stations, jobs, rateLimiter, new CustomPurposeDictionary());
    }

    // ------------------------------------------------------------ 모임

    public CreateMeetingResponse create(CreateMeetingRequest req, String clientIp) {
        rateLimiter.check(RateLimiter.Action.CREATE_MEETING, clientIp);
        String share = Tokens.newToken();
        String host = Tokens.newToken();
        Instant now = clock.instant();
        long id = repo.createMeeting(Tokens.hash(share), Tokens.hash(host), blankToNull(req.title()),
                req.subpurposeCode().name(), knownTheme(req.customPurpose()), now.plus(LOCATION_RETENTION));
        Meeting m = repo.meetingById(id).orElseThrow();
        return new CreateMeetingResponse(share, host, view(m, true, null));
    }

    public MeetingView get(String shareToken, String authorization) {
        Meeting m = meeting(shareToken);
        String bearer = Tokens.bearer(authorization);
        boolean host = bearer != null && repo.isHost(m.id(), Tokens.hash(bearer));
        Long me = bearer == null ? null : repo.participantByTokenHash(Tokens.hash(bearer))
                .filter(p -> p.meetingId() == m.id()).map(Participant::id).orElse(null);
        return view(m, host, me);
    }

    public MeetingView update(String shareToken, String authorization, UpdateMeetingRequest req) {
        Meeting m = meeting(shareToken);
        requireHost(m, authorization);
        repo.updateMeeting(m.id(), blankToNull(req.title()),
                req.subpurposeCode() == null ? null : req.subpurposeCode().name());
        if (req.subpurposeCode() != null) {
            repo.updateCustomPurpose(m.id(), knownTheme(req.customPurpose()));   // 목적을 바꾸면 해석도 새로 (D-40)
        }
        return view(repo.meetingById(m.id()).orElseThrow(), true, null);
    }

    public void delete(String shareToken, String authorization) {
        Meeting m = meeting(shareToken);
        requireHost(m, authorization);
        repo.deleteMeeting(m.id());
    }

    // ------------------------------------------------------------ 참여자

    public JoinResponse join(String shareToken, JoinRequest req, String clientIp) {
        rateLimiter.check(RateLimiter.Action.JOIN_MEETING, clientIp);
        Meeting m = meeting(shareToken);
        if (repo.countParticipants(m.id()) >= MAX_PARTICIPANTS) {
            throw new BusinessException(ErrorCode.CONFLICT, "참여자는 " + MAX_PARTICIPANTS + "명까지예요.");
        }
        String nickname = req.nickname().strip();
        if (repo.nicknameTaken(m.id(), nickname, null)) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 쓰는 이름이에요. 다른 이름을 적어 주세요.");
        }
        Origins.Origin o = resolve(nickname, req.origin(), req.originStationId());
        String token = Tokens.newToken();
        long id;
        try {
            id = repo.addParticipant(m.id(), Tokens.hash(token), nickname, o.near(),
                    pref(req.preference()).name(), limit(req.maxTravelMinutes()), req.maxTransfers(),
                    req.maxWalkingMinutes(), Boolean.TRUE.equals(req.shareRoute()), o.lat(), o.lng(), m.expiresAt(),
                    false);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 쓰는 이름이에요. 다른 이름을 적어 주세요.");
        }
        return new JoinResponse(token, participantView(repo.participantById(id).orElseThrow(), id));
    }

    /**
     * 주최자가 참여자를 직접 추가한다 (D-56, 기본 흐름). 토큰은 만들지만 돌려주지 않는다 — 그 사람은 링크로 본인 확인을 할 수 없고,
     * 주최자가 고치고 뺀다. 원하는 사람은 공유 링크로 직접 참여(join)할 수 있다.
     */
    public ParticipantView addByHost(String shareToken, String authorization, JoinRequest req, String clientIp) {
        rateLimiter.check(RateLimiter.Action.JOIN_MEETING, clientIp);
        Meeting m = meeting(shareToken);
        requireHost(m, authorization);
        if (repo.countParticipants(m.id()) >= MAX_PARTICIPANTS) {
            throw new BusinessException(ErrorCode.CONFLICT, "참여자는 " + MAX_PARTICIPANTS + "명까지예요.");
        }
        String nickname = req.nickname().strip();
        if (repo.nicknameTaken(m.id(), nickname, null)) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 쓰는 이름이에요. 다른 이름을 적어 주세요.");
        }
        Origins.Origin o = resolve(nickname, req.origin(), req.originStationId());
        long id;
        try {
            id = repo.addParticipant(m.id(), Tokens.hash(Tokens.newToken()), nickname, o.near(),
                    pref(req.preference()).name(), limit(req.maxTravelMinutes()), req.maxTransfers(),
                    req.maxWalkingMinutes(), false, o.lat(), o.lng(), m.expiresAt(), true);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 쓰는 이름이에요. 다른 이름을 적어 주세요.");
        }
        return participantView(repo.participantById(id).orElseThrow(), null);
    }

    public ParticipantView updateParticipant(long id, String authorization, UpdateParticipantRequest req) {
        Participant p = editable(id, authorization);
        String nickname = req.nickname() == null ? null : req.nickname().strip();
        if (nickname != null && repo.nicknameTaken(p.meetingId(), nickname, p.id())) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 쓰는 이름이에요. 다른 이름을 적어 주세요.");
        }
        Origins.Origin o = req.origin() == null && blankToNull(req.originStationId()) == null ? null
                : resolve(nickname == null ? p.nickname() : nickname, req.origin(), req.originStationId());
        Meeting m = repo.meetingById(p.meetingId()).orElseThrow();
        if (req.changesRecommendationInput()) {
            repo.updateParticipant(p.id(), nickname, o == null ? null : o.near(),
                    req.preference() == null ? null : req.preference().name(), req.maxTravelMinutes(),
                    req.maxTransfers(), Boolean.TRUE.equals(req.clearMaxTransfers()), req.maxWalkingMinutes(),
                    Boolean.TRUE.equals(req.clearMaxWalkingMinutes()), o == null ? null : o.lat(),
                    o == null ? null : o.lng(), m.expiresAt());
        }
        if (req.shareRoute() != null) {
            repo.updateShareRoute(p.id(), req.shareRoute());   // version 그대로: 기존 결과가 stale 이 되지 않음
        }
        Participant updated = repo.participantById(p.id()).orElseThrow();
        return participantView(updated, updated.addedByHost() ? null : p.id());
    }

    /** 본인이거나, 주최자가 직접 추가한 참여자를 그 모임의 주최자가 고치는 경우 (D-56). 링크로 들어온 사람은 본인만. */
    private Participant editable(long id, String authorization) {
        Participant p = repo.participantById(id).orElseThrow(this::participantNotFound);
        String hash = Tokens.hash(requireBearer(authorization));
        if (p.addedByHost() && repo.isHost(p.meetingId(), hash)) {
            return p;
        }
        return self(id, authorization);
    }

    /** 본인 또는 주최자가 삭제. 원본 좌표도 즉시 지운다 (15.2). */
    public void deleteParticipant(long id, String authorization) {
        Participant p = repo.participantById(id).orElseThrow(this::participantNotFound);
        String bearer = requireBearer(authorization);
        String hash = Tokens.hash(bearer);
        boolean self = repo.participantByTokenHash(hash).map(x -> x.id() == p.id()).orElse(false);
        if (!self && !repo.isHost(p.meetingId(), hash)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "본인이나 주최자만 뺄 수 있어요.");
        }
        repo.deleteParticipant(p.id());
    }

    // ------------------------------------------------------------ 추천

    /** 주최자가 추천 실행. 실행 중인 작업이 있으면 그것을 돌려준다 (14.3). */
    public JobView recommend(String shareToken, String authorization, RecommendationJobService.Method method) {
        return recommend(shareToken, authorization, method, List.of());
    }

    public JobView recommend(String shareToken, String authorization, RecommendationJobService.Method method,
                             List<String> excludeStationIds) {
        return recommend(shareToken, authorization, method, excludeStationIds, null);
    }

    /**
     * @param excludeStationIds 후보에서 뺄 역 (D-57 "이 후보 빼고 다시"). 빈 목록이면 제외 없음
     * @param clientIp          요청 IP (IP 당 추천 제한, 2026-12-02 점검 B-5). null 이면 제한하지 않음 (내부 호출·테스트)
     */
    public JobView recommend(String shareToken, String authorization, RecommendationJobService.Method method,
                             List<String> excludeStationIds, String clientIp) {
        Meeting m = meeting(shareToken);
        requireHost(m, authorization);
        List<Participant> ps = repo.participants(m.id());
        if (ps.size() < 2) {
            throw new BusinessException(ErrorCode.CONFLICT, "참여자가 2명 이상이어야 추천할 수 있어요.");
        }
        Map<Long, MeetingRepository.Location> locations = repo.locations(m.id());
        List<String> missing = ps.stream().filter(p -> !locations.containsKey(p.id())).map(Participant::nickname).toList();
        if (!missing.isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, String.join(", ", missing)
                    + "님의 출발지가 없어요 (보관 기간이 지나 삭제됐을 수 있어요). 출발지를 다시 입력해 주세요.");
        }
        List<PrototypeRecommendationRequest.Participant> input = new ArrayList<>();
        for (Participant p : ps) {
            MeetingRepository.Location loc = locations.get(p.id());
            input.add(new PrototypeRecommendationRequest.Participant(p.nickname(),
                    new PrototypeRecommendationRequest.Origin(p.displayLocation(), loc.lat(), loc.lng()), null,
                    p.maxTravelMinutes(), p.maxTransfers(), p.maxWalkingMinutes(),
                    TransitPreference.valueOf(p.preference())));
        }
        var request = new PrototypeRecommendationRequest(Subpurpose.valueOf(m.subpurposeCode()), input,
                m.customPurpose(),
                excludeStationIds == null || excludeStationIds.isEmpty() ? null : List.copyOf(excludeStationIds));
        // 주최자·출발지 확인을 통과한 요청만 센다 (잘못된 요청으로 제한이 차지 않게)
        if (clientIp != null) {
            rateLimiter.check(RateLimiter.Action.RECOMMEND, clientIp);
        }
        var ref = new RecommendationJobService.MeetingRef(m.id(), ps.stream().map(Participant::id).toList(),
                ps.stream().map(Participant::version).toList());
        JobView job = jobs.start(request, method, ref);
        return meetingView(job, m.id(), null, true);   // 주최자가 실행
    }

    /**
     * 모임 추천 결과 조회 (공유 토큰 필요). 경로 상세(구간·도보)는 다음 사람 것만 보인다 (15.2, D-35):
     * 조회자 본인 + 경로 공개에 동의한 참여자(조회자가 이 모임의 참여자나 주최자일 때만).
     * 어느 쪽이든 추천 실행 때와 입력 버전이 같아야 한다 (같은 이름의 다른 사람·바뀐 출발지의 경로를 보이지 않음).
     * 참여자 정보가 바뀌었으면 stale = true ("입력이 바뀌었어요, 다시 추천받기", 14.2).
     */
    public JobView recommendation(String recommendationId, String shareToken, String authorization) {
        return recommendation(recommendationId, shareToken, authorization, null);
    }

    /**
     * @param hostToken 주최자 토큰 (선택, X-Host-Token). 맞으면 주최자가 직접 추가한 참여자의 경로도 전체를 보여 준다 (D-59)
     */
    public JobView recommendation(String recommendationId, String shareToken, String authorization, String hostToken) {
        if (shareToken == null || shareToken.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "공유 링크 정보가 필요해요.");
        }
        JobView job = jobs.get(recommendationId);
        Long meetingId = job.meetingId();
        if (meetingId == null || !repo.shareMatches(meetingId, Tokens.hash(shareToken))) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "추천 결과를 찾을 수 없어요.");
        }
        String bearer = Tokens.bearer(authorization);
        Optional<Participant> viewer = bearer == null ? Optional.empty()
                : repo.participantByTokenHash(Tokens.hash(bearer)).filter(p -> p.meetingId() == meetingId);
        boolean hostViewer = (bearer != null && repo.isHost(meetingId, Tokens.hash(bearer)))
                || (hostToken != null && !hostToken.isBlank() && repo.isHost(meetingId, Tokens.hash(hostToken.strip())));
        boolean member = viewer.isPresent() || hostViewer;
        List<Participant> current = repo.participants(meetingId);
        return meetingView(job, current, visibleRouteOwners(viewer.orElse(null), member, hostViewer, current,
                meetingId, job.participantVersions()), member);
    }

    static boolean canViewSnapshotRoute(Participant participant, long meetingId, Map<Long, Integer> versions) {
        return participant.meetingId() == meetingId && versions != null
                && Objects.equals(versions.get(participant.id()), participant.version());
    }

    /** 경로 전체를 보여 줄 참여자 이름들 (D-35, D-59). 주최자가 직접 추가한 참여자는 넣지 않는 형식. */
    static Set<String> visibleRouteOwners(Participant viewer, boolean member, List<Participant> current,
                                          long meetingId, Map<Long, Integer> versions) {
        return visibleRouteOwners(viewer, member, false, current, meetingId, versions);
    }

    /**
     * 경로 전체(FULL)를 보여 줄 참여자 이름들: 본인 + (모임 구성원이 볼 때) 공개 동의한 참여자(D-35)
     * + (주최자가 볼 때) 주최자가 직접 추가한 참여자(D-59). 모두 실행 때와 입력 버전이 같을 때만.
     */
    static Set<String> visibleRouteOwners(Participant viewer, boolean member, boolean hostViewer,
                                          List<Participant> current, long meetingId, Map<Long, Integer> versions) {
        Set<String> names = new HashSet<>();
        if (viewer != null && canViewSnapshotRoute(viewer, meetingId, versions)) {
            names.add(viewer.nickname());
        }
        if (member) {
            current.stream().filter(p -> p.shareRoute() || (hostViewer && p.addedByHost()))
                    .filter(p -> canViewSnapshotRoute(p, meetingId, versions))
                    .forEach(p -> names.add(p.nickname()));
        }
        return names;
    }

    /** @param member 조회자가 모임 참여자·주최자인지 (다른 참여자의 탑승 구간을 볼 수 있음) */
    private JobView meetingView(JobView job, long meetingId, String myNickname, boolean member) {
        return meetingView(job, repo.participants(meetingId), myNickname == null ? Set.of() : Set.of(myNickname),
                member);
    }

    private JobView meetingView(JobView job, List<Participant> current, Set<String> full, boolean member) {
        Boolean stale = null;
        if (job.participantVersions() != null) {
            Map<Long, Integer> now = current.stream().collect(Collectors.toMap(Participant::id, Participant::version));
            stale = !now.equals(job.participantVersions());
        }
        return job.withMeetingView(stale, hideRoutes(job.result(), full, member));
    }

    /** 조회자 본인(myNickname)만 전체, 다른 사람은 탑승 구간만. myNickname 이 없으면(공유 링크만) 다른 사람 경로는 숨김. */
    static RecommendationResult hideOthersRoutes(RecommendationResult r, String myNickname) {
        return hideRoutes(r, myNickname == null ? Set.of() : Set.of(myNickname), myNickname != null);
    }

    /** 모임 구성원이 볼 때: myNickname 과 fullRouteNicknames 는 전체, 나머지는 탑승 구간만 (D-59). */
    static RecommendationResult hideOthersRoutes(RecommendationResult r, String myNickname, Set<String> fullRouteNicknames) {
        Set<String> full = new HashSet<>(fullRouteNicknames);
        if (myNickname != null) {
            full.add(myNickname);
        }
        return hideRoutes(r, full, true);
    }

    static RecommendationResult hideRoutesExcept(RecommendationResult r, Set<String> visible) {
        return hideRoutes(r, visible, true);
    }

    /**
     * 다른 참여자의 경로는 집 근처를 가린다 (명세서 15.2, D-35, D-59).
     * <ul>
     *   <li>FULL ({@code full} 에 든 사람): 전체 구간</li>
     *   <li>TRANSIT_ONLY (모임 구성원이 볼 때 그 밖의 참여자): 처음·마지막 도보 구간을 빼 실제 출발·도착 좌표가
     *       드러나지 않게 하고, 지하철·버스 탑승 구간과 그 사이 환승 도보만 남긴다. 도보 시간·도보 안내는 비운다</li>
     *   <li>공유 링크만 가진 사람: 다른 참여자의 구간을 주지 않는다. 이동시간·환승 수만 보인다</li>
     * </ul>
     * 지도에는 nearPoint("○○역 근처"의 역 좌표)에 출발 표시를 찍는다.
     */
    static RecommendationResult hideRoutes(RecommendationResult r, Set<String> full, boolean member) {
        if (r == null || r.recommendations() == null) {
            return r;
        }
        return new RecommendationResult(r.status(), r.subpurposeCode(), r.versions(),
                hideCards(r.recommendations(), full, member), r.commonSummary(), r.noCandidateWithinLimits(),
                r.warnings(), r.usage(), r.midpoint(), r.nearbyRecommendations() == null ? null
                        : hideCards(r.nearbyRecommendations(), full, member), r.customPurpose());
    }

    private static List<RecommendationResult.Card> hideCards(List<RecommendationResult.Card> in, Set<String> full,
                                                             boolean member) {
        return in.stream().map(c -> c.withParticipants(
                c.participants().stream().map(t -> full.contains(t.nickname()) ? withScope(t, t.legs(), "FULL")
                        : new RecommendationResult.ParticipantTravel(t.nickname(), t.durationMinutes(), t.transferCount(),
                                null, t.limitMinutes(), t.withinLimit(), member ? transitOnly(t.legs()) : null, false,
                                null, t.originNear(), t.preference(), null, t.nearPoint(),
                                member ? "TRANSIT_ONLY" : null)).toList())).toList();
    }

    private static RecommendationResult.ParticipantTravel withScope(RecommendationResult.ParticipantTravel t,
                                                                    List<com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg> legs,
                                                                    String scope) {
        return new RecommendationResult.ParticipantTravel(t.nickname(), t.durationMinutes(), t.transferCount(),
                t.walkingMinutes(), t.limitMinutes(), t.withinLimit(), legs, t.walkingEstimated(), t.walkNote(),
                t.originNear(), t.preference(), t.preferenceScore(), t.nearPoint(), scope);
    }

    /** 처음과 마지막 도보 구간을 뺀다 (집·회사 근처 좌표). 탑승 구간이 없으면 빈 목록. */
    static List<com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg> transitOnly(
            List<com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg> legs) {
        if (legs == null || legs.isEmpty()) {
            return List.of();
        }
        int from = 0;
        int to = legs.size();
        while (from < to && legs.get(from).mode() == com.example.meetpoint.transit.client.TransitRouteClient.Mode.WALKING) {
            from++;
        }
        while (to > from && legs.get(to - 1).mode() == com.example.meetpoint.transit.client.TransitRouteClient.Mode.WALKING) {
            to--;
        }
        return List.copyOf(legs.subList(from, to));
    }

    // ------------------------------------------------------------ 투표·확정 (D-54)

    /** 참여자가 가장 최근 추천의 후보 중 한 곳에 투표한다 (다시 누르면 다른 후보로 바뀜). */
    public MeetingView vote(String shareToken, String authorization, PickRequest req) {
        Meeting m = meeting(shareToken);
        Participant me = member(m, authorization);
        String latest = requirePickable(m, req);
        repo.upsertVote(latest, me.id(), req.stationGroupId(), clock.instant());
        return view(m, repo.isHost(m.id(), Tokens.hash(Tokens.bearer(authorization))), me.id());
    }

    /** 참여자가 가장 최근 추천에 대한 자기 표를 거둔다. */
    public MeetingView unvote(String shareToken, String authorization) {
        Meeting m = meeting(shareToken);
        Participant me = member(m, authorization);
        repo.latestRecommendationId(m.id()).ifPresent(latest -> repo.deleteVote(latest, me.id()));
        return view(m, repo.isHost(m.id(), Tokens.hash(Tokens.bearer(authorization))), me.id());
    }

    /** 주최자가 만날 곳을 확정한다 (모두의 화면에 표시). 다시 확정하면 바뀐다. */
    public MeetingView confirm(String shareToken, String authorization, PickRequest req) {
        Meeting m = meeting(shareToken);
        requireHost(m, authorization);
        String latest = requirePickable(m, req);
        String name = repo.displayedCandidateName(latest, req.stationGroupId()).orElseThrow();
        repo.confirm(m.id(), req.stationGroupId(), name, latest, clock.instant());
        return view(m, true, myParticipantId(m, authorization));
    }

    public MeetingView unconfirm(String shareToken, String authorization) {
        Meeting m = meeting(shareToken);
        requireHost(m, authorization);
        repo.clearConfirmation(m.id());
        return view(m, true, myParticipantId(m, authorization));
    }

    /** 가장 최근 추천이 끝났고, 고른 곳이 그 결과 카드에 나온 후보인지 확인. 확인된 추천 id 를 돌려준다. */
    private String requirePickable(Meeting m, PickRequest req) {
        String latest = repo.latestRecommendationId(m.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT, "아직 추천 결과가 없어요."));
        if (!latest.equals(req.recommendationId())) {
            throw new BusinessException(ErrorCode.CONFLICT, "추천이 새로 나왔어요. 새로고침한 뒤 다시 골라 주세요.");
        }
        String status = repo.recommendationStatus(latest).orElse("");
        if (!status.equals("DONE") && !status.equals("PARTIAL")) {
            throw new BusinessException(ErrorCode.CONFLICT, "추천이 끝난 뒤에 고를 수 있어요.");
        }
        if (repo.displayedCandidateName(latest, req.stationGroupId()).isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "이번 추천 결과에 없는 곳이에요.");
        }
        return latest;
    }

    private Participant member(Meeting m, String authorization) {
        return repo.participantByTokenHash(Tokens.hash(requireBearer(authorization)))
                .filter(p -> p.meetingId() == m.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.FORBIDDEN, "모임에 참여한 사람만 투표할 수 있어요."));
    }

    private Long myParticipantId(Meeting m, String authorization) {
        String bearer = Tokens.bearer(authorization);
        return bearer == null ? null : repo.participantByTokenHash(Tokens.hash(bearer))
                .filter(p -> p.meetingId() == m.id()).map(Participant::id).orElse(null);
    }

    private Decision decision(long meetingId, String latest, Long me) {
        List<MeetingRepository.Vote> votes = latest == null ? List.of() : repo.votes(latest);
        Map<String, List<String>> byPlace = new LinkedHashMap<>();
        for (MeetingRepository.Vote v : votes) {
            byPlace.computeIfAbsent(v.stationGroupId(), k -> new ArrayList<>()).add(v.nickname());
        }
        List<Tally> tallies = byPlace.entrySet().stream()
                .map(e -> new Tally(e.getKey(), e.getValue().size(), List.copyOf(e.getValue())))
                .sorted(java.util.Comparator.comparingInt(Tally::count).reversed()
                        .thenComparing(Tally::stationGroupId))
                .toList();
        String myVote = me == null ? null : votes.stream().filter(v -> v.participantId() == me)
                .map(MeetingRepository.Vote::stationGroupId).findFirst().orElse(null);
        ConfirmedView confirmed = repo.confirmation(meetingId).map(c -> new ConfirmedView(c.stationGroupId(),
                c.stationName(), c.confirmedAt(), Objects.equals(c.recommendationId(), latest),
                WalkCourses.confirmedArrival(c.stationGroupId(), c.stationName()))).orElse(null);
        return new Decision(latest, tallies, myVote, confirmed);
    }

    // ------------------------------------------------------------ 공통

    private Meeting meeting(String shareToken) {
        if (shareToken == null || shareToken.isBlank() || shareToken.length() > 100) {
            throw meetingNotFound();
        }
        return repo.meetingByShareHash(Tokens.hash(shareToken)).orElseThrow(this::meetingNotFound);
    }

    private void requireHost(Meeting m, String authorization) {
        if (!repo.isHost(m.id(), Tokens.hash(requireBearer(authorization)))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "주최자만 할 수 있어요.");
        }
    }

    private Participant self(long id, String authorization) {
        Participant me = repo.participantByTokenHash(Tokens.hash(requireBearer(authorization)))
                .orElseThrow(() -> new BusinessException(ErrorCode.FORBIDDEN, "본인 정보만 바꿀 수 있어요."));
        if (me.id() != id) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "본인 정보만 바꿀 수 있어요.");
        }
        return me;
    }

    private static String requireBearer(String authorization) {
        String t = Tokens.bearer(authorization);
        if (t == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "이 작업에는 주최자 또는 참여자 확인이 필요해요.");
        }
        return t;
    }

    /** 출발지 확인 (수도권 범위, 15분 도보·버스 근사)과 공유용 표시 계산. */
    private Origins.Origin resolve(String nickname, PrototypeRecommendationRequest.Origin origin, String stationId) {
        if (origin == null && blankToNull(stationId) == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "출발지를 골라 주세요.");
        }
        StationData data = stations.get();
        return Origins.resolve(new PrototypeRecommendationRequest.Participant(nickname, origin,
                blankToNull(stationId), null, null, null), data);
    }

    private MeetingView view(Meeting m, boolean host, Long me) {
        List<ParticipantView> ps = repo.participants(m.id()).stream().map(p -> participantView(p, me)).toList();
        String latest = repo.latestRecommendationId(m.id()).orElse(null);
        return new MeetingView(m.title(), m.subpurposeCode(), Subpurpose.valueOf(m.subpurposeCode()).label(),
                m.createdAt(), m.expiresAt(), ps, latest, host, me, customView(m), decision(m.id(), latest, me));
    }

    /** 사전에 없는 테마 코드는 지운다 (검색어·방식은 둔다). */
    private PrototypeRecommendationRequest.CustomPurpose knownTheme(PrototypeRecommendationRequest.CustomPurpose c) {
        if (c == null) {
            return null;
        }
        String theme = dictionary.theme(c.themeCode()).map(CustomPurposeDictionary.Theme::code).orElse(null);
        String keyword = c.keyword() == null || c.keyword().isBlank() ? null : c.keyword().trim();
        String source = c.source() == null ? PurposeInterpreter.Source.FALLBACK.name() : c.source();
        return new PrototypeRecommendationRequest.CustomPurpose(theme, keyword, source);
    }

    private CustomPurposeView customView(Meeting m) {
        PrototypeRecommendationRequest.CustomPurpose c = m.customPurpose();
        if (c == null) {
            return null;
        }
        var theme = dictionary.theme(c.themeCode()).orElse(null);
        PurposeInterpreter.Source source;
        try {
            source = PurposeInterpreter.Source.valueOf(c.source());
        } catch (IllegalArgumentException e) {
            source = PurposeInterpreter.Source.FALLBACK;
        }
        String message = new PurposeInterpreter.Interpretation(Subpurpose.valueOf(m.subpurposeCode()), theme,
                c.keyword(), source).message();
        return new CustomPurposeView(theme == null ? null : theme.code(), theme == null ? null : theme.label(),
                c.keyword(), source.name(), message);
    }

    private static ParticipantView participantView(Participant p, Long me) {
        return new ParticipantView(p.id(), p.nickname(), p.displayLocation(), p.hasLocation(), p.preference(),
                p.maxTravelMinutes(), p.maxTransfers(), p.maxWalkingMinutes(), me != null && me == p.id(),
                p.shareRoute(), p.addedByHost());
    }

    private static TransitPreference pref(TransitPreference p) {
        return p == null ? TransitPreference.OPTIMAL : p;
    }

    private static int limit(Integer minutes) {
        return minutes == null ? PrototypeRecommendationRequest.Participant.DEFAULT_MAX_TRAVEL_MINUTES : minutes;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private BusinessException meetingNotFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "모임을 찾을 수 없어요. 링크를 확인해 주세요.");
    }

    private BusinessException participantNotFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "참여자를 찾을 수 없어요.");
    }
}
