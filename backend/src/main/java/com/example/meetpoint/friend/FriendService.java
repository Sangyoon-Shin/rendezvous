package com.example.meetpoint.friend;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.Actor;
import com.example.meetpoint.friend.FriendDtos.FriendView;
import com.example.meetpoint.friend.FriendDtos.FriendsView;
import com.example.meetpoint.friend.FriendDtos.GroupView;
import com.example.meetpoint.friend.FriendDtos.InviteResult;
import com.example.meetpoint.friend.FriendDtos.PersonView;
import com.example.meetpoint.friend.FriendDtos.SharedMeeting;
import com.example.meetpoint.friend.FriendDtos.Companion;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.friend.FriendDtos.RequestResult;
import com.example.meetpoint.friend.FriendRepository.Person;
import com.example.meetpoint.meeting.MeetingRepository.Meeting;
import com.example.meetpoint.meeting.MeetingService;
import com.example.meetpoint.member.MemberService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 친구 · 그룹 · 자주 만난 친구 · 모임 초대 (W-4, specs/002-friends). 로그인 회원끼리만.
 * 로그에는 회원 번호와 개수만 남기고 닉네임 · 코드는 남기지 않는다.
 */
@Service
public class FriendService {

    private static final Logger log = LoggerFactory.getLogger(FriendService.class);
    static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 8;
    static final int MAX_FRIENDS = 200;
    static final int MAX_RECEIVED = 50;
    static final int MAX_GROUPS = 20;
    static final int MAX_SHARED = 300;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final FriendRepository repo;
    private final MeetingService meetings;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public FriendService(FriendRepository repo, MeetingService meetings) {
        this(repo, meetings, Clock.systemUTC());
    }

    FriendService(FriendRepository repo, MeetingService meetings, Clock clock) {
        this.repo = repo;
        this.meetings = meetings;
        this.clock = clock;
    }

    // ------------------------------------------------------------ 보기

    public FriendsView view(Long memberId) {
        long me = MemberService.requireLogin(memberId);
        String code = ensureCode(me);
        LocalDate today = LocalDate.now(clock.withZone(SEOUL));
        Instant from = today.withDayOfYear(1).atStartOfDay(SEOUL).toInstant();
        Instant to = today.withDayOfYear(1).plusYears(1).atStartOfDay(SEOUL).toInstant();
        Map<Long, List<Long>> groupsOf = repo.memberships(me);
        var favorites = repo.favorites(me);
        List<FriendView> friends = repo.friends(me, from, to, today).stream()
                .map(f -> new FriendView(f.code(), f.nickname(), groupsOf.getOrDefault(f.id(), List.of()), f.met(),
                        favorites.contains(f.id()), f.lastMet() == null ? null : f.lastMet().toString()))
                .toList();
        return new FriendsView(code, friends, people(repo.received(me)), people(repo.sent(me)),
                repo.groups(me).stream().map(g -> new GroupView(g.id(), g.name(), g.count())).toList());
    }

    /** 친구와 함께한 확정 모임, 최근 날짜부터. 친구가 아니면 404 — 남의 모임 기록을 볼 수 없다. */
    public List<SharedMeeting> sharedMeetings(Long memberId, String code) {
        long me = MemberService.requireLogin(memberId);
        Person friend = find(code);
        if (!repo.areFriends(me, friend.id())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "친구를 찾을 수 없어요.");
        }
        List<FriendRepository.Shared> list = repo.sharedMeetings(me, friend.id(), MAX_SHARED);
        var with = repo.companions(list.stream().map(FriendRepository.Shared::meetingId).toList(), me, friend.id());
        return list.stream().map(s -> new SharedMeeting(s.title(), Subpurpose.valueOf(s.subpurposeCode()).label(),
                s.date().toString(), s.startMin() == null ? null : "%02d:%02d".formatted(s.startMin() / 60, s.startMin() % 60),
                StationDataRepository.displayDistrictName(s.place()),
                with.getOrDefault(s.meetingId(), List.of()).stream().map(c -> new Companion(c.nickname(), c.code())).toList(),
                s.shareToken())).toList();
    }

    /** 내 친구 코드. 처음이면 만든다 (R1). 다른 회원과 겹치면 다시 뽑는다. */
    String ensureCode(long me) {
        for (int i = 0; i < 10; i++) {
            var existing = repo.codeOf(me);
            if (existing.isPresent()) {
                return existing.get();
            }
            repo.setCodeIfEmpty(me, newCode());
        }
        throw new BusinessException(ErrorCode.INTERNAL_ERROR, "친구 코드를 만들지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    }

    String newCode() {
        StringBuilder b = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            b.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return b.toString();
    }

    // ------------------------------------------------------------ 요청 · 수락 · 끊기 (US1)

    @Transactional
    public RequestResult request(Long memberId, String code) {
        long me = MemberService.requireLogin(memberId);
        ensureCode(me);
        Person other = find(code);
        if (other.id() == me) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "내 친구 코드예요. 친구의 코드를 넣어 주세요.");
        }
        if (repo.areFriends(me, other.id())) {
            throw new BusinessException(ErrorCode.CONFLICT, "이미 친구예요.");
        }
        if (repo.hasRequest(other.id(), me)) {   // 상대가 먼저 요청했으면 바로 친구 (spec US1-4)
            befriend(me, other.id());
            return new RequestResult("FRIENDS", person(other));
        }
        if (repo.friendCount(me) >= MAX_FRIENDS) {
            throw new BusinessException(ErrorCode.CONFLICT, "친구는 " + MAX_FRIENDS + "명까지 맺을 수 있어요.");
        }
        if (repo.receivedCount(other.id()) >= MAX_RECEIVED) {
            throw new BusinessException(ErrorCode.CONFLICT, "상대가 받은 요청이 너무 많아요. 나중에 다시 보내 주세요.");
        }
        repo.addRequest(me, other.id());
        log.info("friend request member={} to={}", me, other.id());
        return new RequestResult("REQUESTED", person(other));
    }

    @Transactional
    public PersonView accept(Long memberId, String code) {
        long me = MemberService.requireLogin(memberId);
        Person other = find(code);
        if (!repo.hasRequest(other.id(), me)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "받은 요청을 찾을 수 없어요.");
        }
        befriend(me, other.id());
        return person(other);
    }

    /** 받은 요청 거절 또는 보낸 요청 취소. */
    public void dropRequest(Long memberId, String code) {
        long me = MemberService.requireLogin(memberId);
        Person other = find(code);
        boolean dropped = repo.deleteRequest(other.id(), me) | repo.deleteRequest(me, other.id());
        if (!dropped) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "요청을 찾을 수 없어요.");
        }
    }

    @Transactional
    public void unfriend(Long memberId, String code) {
        long me = MemberService.requireLogin(memberId);
        Person other = find(code);
        if (!repo.unfriend(me, other.id())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "친구를 찾을 수 없어요.");
        }
        log.info("friend removed member={} other={}", me, other.id());
    }

    private void befriend(long me, long other) {
        if (repo.friendCount(me) >= MAX_FRIENDS || repo.friendCount(other) >= MAX_FRIENDS) {
            throw new BusinessException(ErrorCode.CONFLICT, "친구는 " + MAX_FRIENDS + "명까지 맺을 수 있어요.");
        }
        repo.makeFriends(me, other);
        log.info("friend made member={} other={}", me, other);
    }

    // ------------------------------------------------------------ 그룹 (US2)

    @Transactional
    public GroupView addGroup(Long memberId, String name) {
        long me = MemberService.requireLogin(memberId);
        String n = groupName(name);
        try {
            long id = repo.addGroupWithinLimit(me, n, MAX_GROUPS).orElseThrow(() ->
                    new BusinessException(ErrorCode.CONFLICT, "그룹은 " + MAX_GROUPS + "개까지 만들 수 있어요."));
            return new GroupView(id, n, 0);
        } catch (DuplicateKeyException e) {
            throw sameName();
        }
    }

    public void renameGroup(Long memberId, long id, String name) {
        long me = MemberService.requireLogin(memberId);
        try {
            if (!repo.renameGroup(me, id, groupName(name))) {
                throw groupNotFound();
            }
        } catch (DuplicateKeyException e) {
            throw sameName();
        }
    }

    public void deleteGroup(Long memberId, long id) {
        if (!repo.deleteGroup(MemberService.requireLogin(memberId), id)) {
            throw groupNotFound();
        }
    }

    /** 친구를 넣을 내 그룹을 정한다 (빈 목록이면 모든 그룹에서 뺌). 남의 그룹 id 가 섞이면 거절한다. */
    @Transactional
    public void setGroups(Long memberId, String code, List<Long> groupIds) {
        long me = MemberService.requireLogin(memberId);
        Person friend = find(code);
        if (!repo.areFriends(me, friend.id())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "친구를 찾을 수 없어요.");
        }
        List<Long> ids = List.copyOf(new LinkedHashSet<>(groupIds));
        if (repo.ownedGroupCount(me, ids) != ids.size()) {
            throw groupNotFound();
        }
        repo.setGroups(me, friend.id(), ids);
    }

    /** 내 그룹에 넣을 친구를 통째로 정한다. 친구가 아닌 코드가 섞이면 아무것도 바꾸지 않는다. */
    @Transactional
    public void setMembers(Long memberId, long groupId, List<String> codes) {
        long me = MemberService.requireLogin(memberId);
        if (repo.ownedGroupCount(me, List.of(groupId)) != 1) {
            throw groupNotFound();
        }
        List<Long> ids = new LinkedHashSet<>(codes).stream().map(c -> find(c).id()).distinct().toList();
        for (long id : ids) {
            if (!repo.areFriends(me, id)) {
                throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "친구만 그룹에 넣을 수 있어요.");
            }
        }
        repo.setMembers(groupId, ids);
    }

    // ------------------------------------------------------------ 즐겨찾기

    /** 친구 즐겨찾기 켜기 · 끄기. 그룹 · 순위와 따로 관리한다 (상윤 12-17). */
    public void favorite(Long memberId, String code, boolean on) {
        long me = MemberService.requireLogin(memberId);
        Person friend = find(code);
        if (!repo.areFriends(me, friend.id())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "친구를 찾을 수 없어요.");
        }
        repo.setFavorite(me, friend.id(), on);
    }

    // ------------------------------------------------------------ 모임 초대 (US4)

    /** 방장이 친구들을 모임에 초대한다. 친구가 아닌 코드가 섞이면 아무도 초대하지 않는다. */
    @Transactional
    public InviteResult invite(String shareToken, Actor actor, List<String> codes) {
        Meeting m = meetings.meeting(shareToken);
        meetings.requireHost(m, actor);
        long me = MemberService.requireLogin(actor.memberId());
        List<Person> people = new LinkedHashSet<>(codes).stream().map(this::find).toList();
        for (Person p : people) {
            if (!repo.areFriends(me, p.id())) {
                throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "친구만 초대할 수 있어요.");
            }
        }
        people.forEach(p -> repo.invite(m.id(), p.id(), me, shareToken));
        log.info("meeting invite meeting={} count={}", m.id(), people.size());
        return new InviteResult(people.size());
    }

    // ------------------------------------------------------------ 내부

    /** 없는 코드 · 형식이 틀린 코드는 같은 404 — 코드가 있는지 흘리지 않는다. */
    private Person find(String code) {
        String c = code == null ? "" : code.strip().toUpperCase(Locale.ROOT).replace("-", "");
        if (c.length() != CODE_LENGTH) {
            throw codeNotFound();
        }
        return repo.byCode(c).orElseThrow(FriendService::codeNotFound);
    }

    private static String groupName(String name) {
        String n = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (n.isEmpty() || n.length() > 12) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "그룹 이름은 1~12자로 지어 주세요.");
        }
        return n;
    }

    private static List<PersonView> people(List<Person> ps) {
        return ps.stream().map(FriendService::person).toList();
    }

    private static PersonView person(Person p) {
        return new PersonView(p.code(), p.nickname());
    }

    private static BusinessException codeNotFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "그 코드의 회원을 찾을 수 없어요.");
    }

    private static BusinessException groupNotFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "그룹을 찾을 수 없어요.");
    }

    private static BusinessException sameName() {
        return new BusinessException(ErrorCode.CONFLICT, "같은 이름의 그룹이 있어요.");
    }
}
