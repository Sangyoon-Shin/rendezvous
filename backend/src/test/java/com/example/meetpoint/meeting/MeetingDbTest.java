package com.example.meetpoint.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.common.security.Tokens;
import com.example.meetpoint.meeting.MeetingDtos.CreateMeetingRequest;
import com.example.meetpoint.meeting.MeetingDtos.JoinRequest;
import com.example.meetpoint.meeting.MeetingDtos.UpdateParticipantRequest;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.PrototypeRecommendationService;
import com.example.meetpoint.recommendation.RecommendationJobService;
import com.example.meetpoint.recommendation.RecommendationProgress;
import com.example.meetpoint.recommendation.RecommendationProperties;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.preference.TransitPreference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * 모임 흐름을 로컬 PostGIS 에 실제로 써 본다 (명세서 15장, 22.5 "다른 참여자 좌표 비노출").
 * 추천 계산은 가짜(외부 호출 없음). DB 가 없거나 V5 미적용이면 건너뛴다. 만든 모임은 지운다.
 */
class MeetingDbTest {

    private static JdbcTemplate jdbc;
    private static MeetingRepository repo;
    private static StationDataRepository stations;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final List<String> created = new java.util.ArrayList<>();

    /** 추천을 바로 끝내지 않고 신호를 기다리는 가짜 계산. 각자 경로 구간 하나를 돌려준다. */
    static final class FakeRecommendation extends PrototypeRecommendationService {
        final CountDownLatch release = new CountDownLatch(1);
        volatile PrototypeRecommendationRequest last;

        FakeRecommendation(StationDataRepository s) {
            super(s, null, null, new RecommendationProperties("서울", "kakao", 40, 50, 5), null);
        }

        @Override
        public List<String> preflight(PrototypeRecommendationRequest request) {
            return request.participants().stream().map(p -> p.origin().label()).toList();
        }

        @Override
        public RecommendationResult recommend(PrototypeRecommendationRequest request, boolean midpoint,
                                              RecommendationProgress progress) {
            last = request;
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            var leg = new TransitRouteClient.RouteLeg(TransitRouteClient.Mode.SUBWAY, 600,
                    List.of(new TransitRouteClient.RoutePoint(37.1, 127.1), new TransitRouteClient.RoutePoint(37.2, 127.2)));
            var travels = request.participants().stream().map(p -> new RecommendationResult.ParticipantTravel(
                    p.nickname(), 25, 0, 3, p.travelLimit(), true, List.of(leg), true, null, p.origin().label(),
                    p.preferenceOrDefault().name(), 100.0)).toList();
            var card = new RecommendationResult.Card("G0017", "강남", List.of(), null, 1, List.of(), null, List.of(),
                    90, null, List.of(), travels);
            return new RecommendationResult("DONE", request.subpurposeCode().name(), null, List.of(card), null, null,
                    List.of(), null, null);
        }
    }

    @BeforeAll
    static void connect() throws Exception {
        Path env = Path.of(".env");
        assumeTrue(Files.exists(env), "backend/.env 없음");
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(env)) {
            p.load(in);
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(p.getProperty("DB_URL"), p.getProperty("DB_USERNAME"),
                p.getProperty("DB_PASSWORD"));
        try (Connection c = ds.getConnection()) {
            assumeTrue(c.isValid(2));
        } catch (Exception e) {
            assumeTrue(false, "DB 연결 안 됨");
        }
        jdbc = new JdbcTemplate(ds);
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('participant_location') IS NOT NULL",
                Boolean.class)), "V5 미적용");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("ds", ds);
        beans.registerSingleton("tx", new DataSourceTransactionManager(ds));
        repo = new MeetingRepository(beans.getBeanProvider(DataSource.class),
                beans.getBeanProvider(PlatformTransactionManager.class));
        stations = new StationDataRepository(beans.getBeanProvider(DataSource.class),
                new RecommendationProperties("서울,경기,인천", "kakao", 40, 4));
    }

    @AfterEach
    void cleanup() {
        for (String share : created) {
            jdbc.update("DELETE FROM meeting WHERE share_token_hash = ?", Tokens.hash(share));
        }
    }

    private FakeRecommendation fake;

    private MeetingService service() {
        fake = new FakeRecommendation(stations);
        var jobs = new RecommendationJobService(fake, null);
        return new MeetingService(repo, stations, jobs, new RateLimiter());
    }

    private static String station(String name) {
        return jdbc.queryForObject("SELECT id FROM station_group WHERE name LIKE ? ORDER BY id LIMIT 1", String.class,
                name + "%");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    /** 여러 명이 같은 순간에 참여해도 정원 8명을 넘지 않는다. */
    @Test
    void simultaneousJoinsNeverExceedCapacity() throws Exception {
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.DINING_MEAL, "동시 참여"), "10.0.1.1");
        created.add(m.shareToken());
        String gangnam = station("강남");
        int tries = 20;
        var start = new CountDownLatch(1);
        var joined = new java.util.concurrent.atomic.AtomicInteger();
        var full = new java.util.concurrent.atomic.AtomicInteger();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(tries);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < tries; i++) {
                int n = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        s.join(m.shareToken(), new JoinRequest("친구" + n, null, gangnam, null, null, null, null),
                                "10.0.2." + n);
                        joined.incrementAndGet();
                    } catch (BusinessException e) {
                        assertThat(e.errorCode()).isEqualTo(ErrorCode.CONFLICT);
                        full.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(joined.get()).isEqualTo(MeetingService.MAX_PARTICIPANTS);
        assertThat(full.get()).isEqualTo(tries - MeetingService.MAX_PARTICIPANTS);
        assertThat(s.get(m.shareToken(), (String) null).participants()).hasSize(MeetingService.MAX_PARTICIPANTS);
    }

    @Test
    void fullFlowKeepsCoordinatesPrivateAndEnforcesRoles() throws Exception {
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.DINING_MEAL, "금요 저녁"), "10.0.0.1");
        created.add(m.shareToken());
        assertThat(m.meeting().host()).isTrue();
        // DB 에는 해시만
        assertThat(jdbc.queryForObject("SELECT count(*) FROM meeting WHERE share_token_hash = ? AND host_token_hash = ?",
                Integer.class, Tokens.hash(m.shareToken()), Tokens.hash(m.hostToken()))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM meeting WHERE share_token_hash = ?", Integer.class,
                m.shareToken())).isZero();

        // 실제 장소 좌표로 참여 (집 근처), 역 id 로 참여
        var home = new PrototypeRecommendationRequest.Origin("우리집", 37.55123, 126.98765);
        var a = s.join(m.shareToken(), new JoinRequest("민수", home, null, 50, null, 15, TransitPreference.BUS_FIRST),
                "10.0.0.2");
        var b = s.join(m.shareToken(), new JoinRequest("지은", null, station("강남"), null, 1, null, null), "10.0.0.3");
        assertThat(a.participant().displayLocation()).endsWith("역 근처");
        assertThat(b.participant().maxTravelMinutes())
                .isEqualTo(PrototypeRecommendationRequest.Participant.DEFAULT_MAX_TRAVEL_MINUTES).isEqualTo(45);

        // 이름 중복
        assertThatThrownBy(() -> s.join(m.shareToken(), new JoinRequest("민수", home, null, 40, null, null, null), "x"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.CONFLICT));

        // 모임 조회: 좌표·토큰·장소 이름이 어떤 응답에도 없다
        var view = s.get(m.shareToken(), bearer(a.participantToken()));
        String json = JSON.writeValueAsString(view) + JSON.writeValueAsString(a) + JSON.writeValueAsString(b);
        assertThat(json).doesNotContain("37.55123", "126.98765", "우리집", Tokens.hash(m.shareToken()));
        assertThat(view.myParticipantId()).isEqualTo(a.participant().id());
        assertThat(view.host()).isFalse();
        assertThat(view.participants()).extracting(MeetingDtos.ParticipantView::me).containsExactly(true, false);
        // 좌표는 participant_location 에만
        assertThat(jdbc.queryForObject("""
                SELECT round(ST_Y(point)::numeric, 5)::float8 FROM participant_location WHERE participant_id = ?""",
                Double.class, a.participant().id())).isEqualTo(37.55123);

        // 남의 정보 수정 불가, 본인 수정 가능
        assertThatThrownBy(() -> s.updateParticipant(b.participant().id(), bearer(a.participantToken()),
                new UpdateParticipantRequest(null, null, null, 30, null, null, null, null, null)))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

        // 추천: 주최자만, 실행 중이면 같은 작업
        assertThatThrownBy(() -> s.recommend(m.shareToken(), bearer(a.participantToken()),
                RecommendationJobService.Method.PURPOSE_FIT))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
        var job1 = s.recommend(m.shareToken(), bearer(m.hostToken()), RecommendationJobService.Method.PURPOSE_FIT);
        var job2 = s.recommend(m.shareToken(), bearer(m.hostToken()), RecommendationJobService.Method.PURPOSE_FIT);
        assertThat(job2.jobId()).isEqualTo(job1.jobId());
        fake.release.countDown();
        await().atMost(Duration.ofSeconds(5))
                .until(() -> s.recommendation(job1.jobId(), m.shareToken(), null).finishedAt() != null);

        // 결과: 공유 토큰 필수, 본인 경로 상세만
        assertThatThrownBy(() -> s.recommendation(job1.jobId(), "wrong-token", null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> s.recommendation(job1.jobId(), null, null)).isInstanceOf(BusinessException.class);
        var asMinsu = s.recommendation(job1.jobId(), m.shareToken(), bearer(a.participantToken()));
        var travels = asMinsu.result().recommendations().get(0).participants();
        assertThat(travels.get(0).nickname()).isEqualTo("민수");
        assertThat(travels.get(0).legs()).isNotEmpty();
        // 다른 사람은 탑승 구간만 (가짜 계산은 지하철 구간 하나라 그대로 남는다, D-59)
        assertThat(travels.get(1).routeScope()).isEqualTo("TRANSIT_ONLY");
        assertThat(travels.get(1).legs()).allSatisfy(l -> assertThat(l.mode()).isNotEqualTo(TransitRouteClient.Mode.WALKING));
        assertThat(travels.get(1).walkingMinutes()).isNull();
        assertThat(asMinsu.stale()).isFalse();

        // 입력이 바뀌면 stale
        s.updateParticipant(a.participant().id(), bearer(a.participantToken()),
                new UpdateParticipantRequest(null, null, null, 45, null, null, null, null, null));
        assertThat(s.recommendation(job1.jobId(), m.shareToken(), null).stale()).isTrue();

        // 주최자가 참여자를 빼면 좌표도 즉시 사라진다
        s.deleteParticipant(b.participant().id(), bearer(m.hostToken()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM participant_location WHERE participant_id = ?",
                Integer.class, b.participant().id())).isZero();
        // 참여자는 다른 사람을 못 뺀다
        var c = s.join(m.shareToken(), new JoinRequest("하늘", null, station("홍대입구"), null, null, null, null), "y");
        assertThatThrownBy(() -> s.deleteParticipant(c.participant().id(), bearer(a.participantToken())))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

        // 보관 기간이 지나면 좌표 삭제 → 추천 실행 시 안내
        // 테스트 모임의 두 행만 과거로 옮겨 실제 모임의 보관 기한을 침범하지 않는다.
        jdbc.update("UPDATE participant_location SET delete_after = TIMESTAMPTZ '1899-12-31' WHERE participant_id IN (?, ?)",
                a.participant().id(), c.participant().id());
        assertThat(repo.purgeExpiredLocations(Instant.parse("1900-01-01T00:00:00Z"))).isEqualTo(2);
        assertThat(s.get(m.shareToken(), (String) null).participants()).allSatisfy(p -> assertThat(p.hasLocation()).isFalse());
        assertThatThrownBy(() -> s.recommend(m.shareToken(), bearer(m.hostToken()),
                RecommendationJobService.Method.PURPOSE_FIT))
                .satisfies(e -> assertThat(e.getMessage()).contains("출발지가 없어요"));

        // 주최자가 모임 삭제 → 전부 사라짐
        s.delete(m.shareToken(), bearer(m.hostToken()));
        assertThatThrownBy(() -> s.get(m.shareToken(), (String) null))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 모임에 끝난 추천 기록을 직접 넣는다 (가짜 계산은 DB 에 기록하지 않으므로). 결과 카드: shown 순서대로 1·2…위. */
    private static String insertRecommendation(String shareToken, Instant createdAt, List<String> shown, String hidden) {
        String id = "test" + Tokens.newToken().substring(0, 20);
        jdbc.update("""
                INSERT INTO recommendation (id, method, status, stage, subpurpose_code, input_snapshot, created_at,
                    meeting_id)
                SELECT ?, 'PURPOSE_FIT', 'DONE', 'DONE', 'DINING_MEAL', '{}'::jsonb, ?, id FROM meeting
                WHERE share_token_hash = ?""", id, java.sql.Timestamp.from(createdAt), Tokens.hash(shareToken));
        for (int i = 0; i < shown.size(); i++) {
            jdbc.update("""
                    INSERT INTO recommendation_candidate (recommendation_id, station_group_id, display_rank, score_a,
                        final_score, estimated_minutes) VALUES (?, ?, ?, 80, 80, '[20, 20]'::jsonb)""",
                    id, shown.get(i), i + 1);
        }
        jdbc.update("""
                INSERT INTO recommendation_candidate (recommendation_id, station_group_id, score_a, final_score,
                    estimated_minutes, excluded_reason) VALUES (?, ?, 70, 70, '[20, 20]'::jsonb, 'NOT_SELECTED')""",
                id, hidden);
        return id;
    }

    @Test
    void confirmedPlaceShowsParticipantChangesSinceTheConfirmedRecommendation() {
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.DINING_MEAL, null), "10.0.1.1");
        created.add(m.shareToken());
        var a = s.join(m.shareToken(), new JoinRequest("민수", null, station("홍대입구"), null, null, null, null), "a");
        var b = s.join(m.shareToken(), new JoinRequest("지은", null, station("강남"), null, null, null, null), "b");
        String gangnam = station("강남");
        String rec = insertRecommendation(m.shareToken(), Instant.now(), List.of(gangnam), station("신촌"));
        // 실제 추천처럼 입력 스냅샷에 참여자 id · version 을 남긴다
        jdbc.update("""
                UPDATE recommendation SET input_snapshot = jsonb_build_object('participants', (
                    SELECT jsonb_agg(jsonb_build_object('participantId', p.id, 'version', p.version))
                    FROM participant p JOIN meeting mt ON mt.id = p.meeting_id WHERE mt.share_token_hash = ?))
                WHERE id = ?""", Tokens.hash(m.shareToken()), rec);

        var confirmed = s.confirm(m.shareToken(), bearer(m.hostToken()), new MeetingDtos.PickRequest(rec, gangnam));
        assertThat(confirmed.decision().confirmed().changedSince()).isNull();

        // 한 명 들어오고, 한 명은 출발지를 바꾸고(version 오름), 한 명은 나간다
        s.join(m.shareToken(), new JoinRequest("다영", null, station("신촌"), null, null, null, null), "c");
        jdbc.update("UPDATE participant SET version = version + 1 WHERE id = ?", a.participant().id());
        jdbc.update("DELETE FROM participant WHERE id = ?", b.participant().id());   // 나감
        var changed = s.get(m.shareToken(), bearer(a.participantToken())).decision().confirmed().changedSince();
        assertThat(changed.joined()).containsExactly("다영");
        assertThat(changed.changed()).containsExactly("민수");
        assertThat(changed.left()).isEqualTo(1);
    }

    private static ErrorCode code(Throwable e) {
        return ((BusinessException) e).errorCode();
    }

    @Test
    void d37_votesAndHostConfirmationFollowTheLatestRecommendation() {
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('meeting_vote') IS NOT NULL",
                Boolean.class)), "V11 미적용");
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.DINING_MEAL, null), "10.0.1.1");
        created.add(m.shareToken());
        var a = s.join(m.shareToken(), new JoinRequest("민수", null, station("홍대입구"), null, null, null, null), "a");
        var b = s.join(m.shareToken(), new JoinRequest("지은", null, station("강남"), null, null, null, null), "b");
        String gangnam = station("강남");
        String hongdae = station("홍대입구");
        String sinchon = station("신촌");

        // 추천 전에는 고를 것이 없다
        assertThatThrownBy(() -> s.vote(m.shareToken(), bearer(a.participantToken()),
                new MeetingDtos.PickRequest("none", gangnam))).satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.CONFLICT));

        String rec1 = insertRecommendation(m.shareToken(), Instant.now().minusSeconds(60), List.of(gangnam, hongdae), sinchon);

        // 다른 보기에서만 노출된 후보도 투표와 확정이 가능하다.
        jdbc.update("""
                UPDATE recommendation_candidate SET display_rank = NULL, excluded_reason = 'NOT_SELECTED',
                    balanced_rank = CASE WHEN station_group_id = ? THEN 5 END,
                    nearby_rank = CASE WHEN station_group_id = ? THEN 1 END
                WHERE recommendation_id = ? AND display_rank IS NOT NULL""", gangnam, hongdae, rec1);

        // 참여자 투표, 바꾸기
        s.vote(m.shareToken(), bearer(a.participantToken()), new MeetingDtos.PickRequest(rec1, gangnam));
        s.vote(m.shareToken(), bearer(b.participantToken()), new MeetingDtos.PickRequest(rec1, gangnam));
        var view = s.vote(m.shareToken(), bearer(b.participantToken()), new MeetingDtos.PickRequest(rec1, hongdae));
        assertThat(view.decision().recommendationId()).isEqualTo(rec1);
        assertThat(view.decision().myVote()).isEqualTo(hongdae);
        assertThat(view.decision().tallies()).extracting(MeetingDtos.Tally::stationGroupId, MeetingDtos.Tally::count)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(gangnam, 1),
                        org.assertj.core.groups.Tuple.tuple(hongdae, 1));
        assertThat(s.get(m.shareToken(), bearer(a.participantToken())).decision().myVote()).isEqualTo(gangnam);

        // 결과 카드에 없던 후보, 지난 추천, 참여하지 않은 사람(주최자 토큰)은 투표할 수 없다
        assertThatThrownBy(() -> s.vote(m.shareToken(), bearer(a.participantToken()),
                new MeetingDtos.PickRequest(rec1, sinchon))).satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.INVALID_INPUT));
        assertThatThrownBy(() -> s.vote(m.shareToken(), bearer(m.hostToken()),
                new MeetingDtos.PickRequest(rec1, gangnam))).satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.FORBIDDEN));

        // 확정은 주최자만. 역 이름을 함께 남긴다
        assertThatThrownBy(() -> s.confirm(m.shareToken(), bearer(a.participantToken()),
                new MeetingDtos.PickRequest(rec1, gangnam))).satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.FORBIDDEN));
        var confirmed = s.confirm(m.shareToken(), bearer(m.hostToken()), new MeetingDtos.PickRequest(rec1, gangnam));
        assertThat(confirmed.decision().confirmed().stationGroupId()).isEqualTo(gangnam);
        assertThat(confirmed.decision().confirmed().stationName()).startsWith("강남");
        assertThat(confirmed.decision().confirmed().fromLatestRecommendation()).isTrue();
        // 추천 결과가 사라져도 지도에 찍을 수 있게 좌표를 준다 (강남역 근처)
        assertThat(confirmed.decision().confirmed().arrivalPoint().lat()).isBetween(37.48, 37.51);
        assertThat(confirmed.decision().confirmed().arrivalPoint().lng()).isBetween(127.01, 127.04);
        // 참여자 화면에도 보인다
        assertThat(s.get(m.shareToken(), (String) null).decision().confirmed()).isNotNull();

        // 다시 추천받으면: 표는 새 추천 기준(비어 있음), 확정은 남되 "이전 추천"으로 표시. 지난 추천에는 못 고른다
        String rec2 = insertRecommendation(m.shareToken(), Instant.now(), List.of(sinchon), gangnam);
        var after = s.get(m.shareToken(), bearer(a.participantToken())).decision();
        assertThat(after.recommendationId()).isEqualTo(rec2);
        assertThat(after.tallies()).isEmpty();
        assertThat(after.myVote()).isNull();
        assertThat(after.confirmed().fromLatestRecommendation()).isFalse();
        assertThatThrownBy(() -> s.vote(m.shareToken(), bearer(a.participantToken()),
                new MeetingDtos.PickRequest(rec1, gangnam))).satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.CONFLICT));

        // 표 거두기, 나간 참여자의 표는 사라짐, 확정 취소
        s.vote(m.shareToken(), bearer(a.participantToken()), new MeetingDtos.PickRequest(rec2, sinchon));
        s.vote(m.shareToken(), bearer(b.participantToken()), new MeetingDtos.PickRequest(rec2, sinchon));
        assertThat(s.unvote(m.shareToken(), bearer(a.participantToken())).decision().tallies())
                .singleElement().satisfies(t -> assertThat(t.voters()).containsExactly("지은"));
        s.deleteParticipant(b.participant().id(), bearer(b.participantToken()));
        assertThat(s.get(m.shareToken(), (String) null).decision().tallies()).isEmpty();
        assertThat(s.unconfirm(m.shareToken(), bearer(m.hostToken())).decision().confirmed()).isNull();
    }

    @Test
    void d39_hostAddsParticipantsDirectlyAndLinkJoinStaysOptional() {
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT count(*) > 0 FROM information_schema.columns
                WHERE table_name = 'participant' AND column_name = 'added_by_host'""", Boolean.class)), "V12 미적용");
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.DINING_MEAL, null), "10.0.2.1");
        created.add(m.shareToken());
        String host = bearer(m.hostToken());

        // 주최자가 직접 추가: 토큰을 돌려주지 않고, 주최자가 추가했다고 표시
        var minsu = s.addByHost(m.shareToken(), host,
                new JoinRequest("민수", null, station("홍대입구"), 40, null, null, null), "h1");
        var jieun = s.addByHost(m.shareToken(), host,
                new JoinRequest("지은", new PrototypeRecommendationRequest.Origin("회사", 37.4979, 127.0276), null,
                        null, 1, null, TransitPreference.SUBWAY_FIRST), "h2");
        assertThat(minsu.addedByHost()).isTrue();
        assertThat(minsu.me()).isFalse();
        assertThat(jieun.displayLocation()).endsWith("역 근처");
        assertThat(jieun.maxTravelMinutes()).isEqualTo(45);

        // 주최자만 추가할 수 있다, 이름 중복 불가
        assertThatThrownBy(() -> s.addByHost(m.shareToken(), (String) null,
                new JoinRequest("하늘", null, station("강남"), null, null, null, null), "h3"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> s.addByHost(m.shareToken(), host,
                new JoinRequest("민수", null, station("강남"), null, null, null, null), "h4"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.CONFLICT));

        // 원하는 사람은 링크로 직접 참여 (본인 토큰을 받음)
        var self = s.join(m.shareToken(), new JoinRequest("하늘", null, station("강남"), null, null, null, null), "h5");
        assertThat(self.participant().addedByHost()).isFalse();
        assertThat(s.get(m.shareToken(), host).participants())
                .extracting(MeetingDtos.ParticipantView::nickname, MeetingDtos.ParticipantView::addedByHost)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("민수", true),
                        org.assertj.core.groups.Tuple.tuple("지은", true),
                        org.assertj.core.groups.Tuple.tuple("하늘", false));

        // 주최자는 자기가 추가한 사람을 고칠 수 있지만, 링크로 들어온 사람은 본인만 고친다
        var edited = s.updateParticipant(minsu.id(), host,
                new UpdateParticipantRequest(null, null, station("신촌"), 50, null, null, null, null, null));
        assertThat(edited.maxTravelMinutes()).isEqualTo(50);
        assertThat(edited.displayLocation()).startsWith("신촌");
        assertThatThrownBy(() -> s.updateParticipant(self.participant().id(), host,
                new UpdateParticipantRequest(null, null, null, 30, null, null, null, null, null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.FORBIDDEN));
        // 링크로 들어온 사람은 남이 추가한 사람을 못 고친다
        assertThatThrownBy(() -> s.updateParticipant(minsu.id(), bearer(self.participantToken()),
                new UpdateParticipantRequest(null, null, null, 30, null, null, null, null, null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo(ErrorCode.FORBIDDEN));

        // 주최자가 뺄 수 있고, 좌표도 함께 지워진다
        s.deleteParticipant(jieun.id(), host);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM participant_location WHERE participant_id = ?",
                Integer.class, jieun.id())).isZero();
    }

    @Test
    void customPurposeInterpretationIsStoredWithoutTextAndUsedForRecommendation() {
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM information_schema.columns "
                + "WHERE table_name = 'meeting' AND column_name = 'custom_source')", Boolean.class)), "V10 미적용");
        MeetingService s = service();
        var custom = new PrototypeRecommendationRequest.CustomPurpose("meat", "삼겹살", "DICTIONARY");
        var m = s.create(new CreateMeetingRequest(Subpurpose.DINING_MEAL, null, custom), "10.0.2.1");
        created.add(m.shareToken());
        assertThat(m.meeting().customPurpose().themeLabel()).isEqualTo("고깃집");
        assertThat(m.meeting().customPurpose().message()).isEqualTo("고깃집 식사 기준으로 찾을게요.");
        assertThat(jdbc.queryForMap("SELECT custom_theme_code, custom_keyword, custom_source FROM meeting "
                + "WHERE share_token_hash = ?", Tokens.hash(m.shareToken())))
                .containsEntry("custom_theme_code", "meat").containsEntry("custom_keyword", "삼겹살")
                .containsEntry("custom_source", "DICTIONARY");

        s.join(m.shareToken(), new JoinRequest("가", null, station("강남"), null, null, null, null), "10.0.2.2");
        s.join(m.shareToken(), new JoinRequest("나", null, station("홍대입구"), null, null, null, null), "10.0.2.3");
        s.recommend(m.shareToken(), bearer(m.hostToken()), RecommendationJobService.Method.PURPOSE_FIT);
        fake.release.countDown();
        await().atMost(Duration.ofSeconds(5)).until(() -> fake.last != null);
        assertThat(fake.last.customPurpose()).isEqualTo(custom);

        // 목적을 바꾸며 해석을 보내지 않으면 지운다. 모르는 테마 코드는 버린다
        s.update(m.shareToken(), bearer(m.hostToken()), new MeetingDtos.UpdateMeetingRequest(Subpurpose.CAFE_TALK, null));
        assertThat(s.get(m.shareToken(), (String) null).customPurpose()).isNull();
        s.update(m.shareToken(), bearer(m.hostToken()), new MeetingDtos.UpdateMeetingRequest(Subpurpose.CAFE_TALK, null,
                new PrototypeRecommendationRequest.CustomPurpose("unknown", "독서실", "LLM")));
        var view = s.get(m.shareToken(), (String) null).customPurpose();
        assertThat(view.themeCode()).isNull();
        assertThat(view.keyword()).isEqualTo("독서실");
    }

    @Test
    void consentedRouteIsVisibleToMembersAndToggleDoesNotMakeResultStale() {
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.DRINKING_GENERAL, null), "10.0.1.1");
        created.add(m.shareToken());
        var a = s.join(m.shareToken(), new JoinRequest("공개", null, station("강남"), null, null, null, null, true),
                "10.0.1.2");
        var b = s.join(m.shareToken(), new JoinRequest("비공개", null, station("홍대입구"), null, null, null, null),
                "10.0.1.3");
        assertThat(a.participant().shareRoute()).isTrue();
        assertThat(b.participant().shareRoute()).isFalse();

        var job = s.recommend(m.shareToken(), bearer(m.hostToken()), RecommendationJobService.Method.PURPOSE_FIT);
        fake.release.countDown();
        await().atMost(Duration.ofSeconds(5))
                .until(() -> s.recommendation(job.jobId(), m.shareToken(), null).finishedAt() != null);

        // 비공개 참여자 B: 본인 + 공개한 A 의 경로가 보인다
        var asB = s.recommendation(job.jobId(), m.shareToken(), bearer(b.participantToken()))
                .result().recommendations().get(0).participants();
        assertThat(asB).allSatisfy(t -> assertThat(t.routeScope()).isEqualTo("FULL"));
        // A: 본인은 전체, B 는 동의 안 함 → 탑승 구간만 (D-59)
        var asA = s.recommendation(job.jobId(), m.shareToken(), bearer(a.participantToken()))
                .result().recommendations().get(0).participants();
        assertThat(asA.get(0).legs()).isNotEmpty();
        assertThat(asA.get(0).routeScope()).isEqualTo("FULL");
        assertThat(asA.get(1).routeScope()).isEqualTo("TRANSIT_ONLY");
        // 공유 링크만: 아무 경로도 안 보임
        assertThat(s.recommendation(job.jobId(), m.shareToken(), null).result().recommendations().get(0)
                .participants()).allSatisfy(t -> assertThat(t.legs()).isNull());

        // 공개 철회: 바로 탑승 구간만으로 줄고, 추천 입력이 아니므로 stale 아님
        s.updateParticipant(a.participant().id(), bearer(a.participantToken()),
                new UpdateParticipantRequest(null, null, null, null, null, null, null, null, null, false));
        var after = s.recommendation(job.jobId(), m.shareToken(), bearer(b.participantToken()));
        assertThat(after.stale()).isFalse();
        assertThat(after.result().recommendations().get(0).participants().get(0).routeScope()).isEqualTo("TRANSIT_ONLY");
    }

    @Test
    void outsideRegionAndMissingTokensAreRejected() {
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.CAFE_TALK, null), "10.0.0.9");
        created.add(m.shareToken());
        assertThatThrownBy(() -> s.join(m.shareToken(), new JoinRequest("부산", new PrototypeRecommendationRequest.Origin(
                "해운대", 35.1587, 129.1604), null, null, null, null, null), "z"))
                .satisfies(e -> assertThat(e.getMessage()).contains("추천 범위").contains("서울, 경기, 인천"));
        // D-55: 경기·인천 출발지도 받는다 (수원역 근처 좌표, 부평역 id)
        assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT count(*) > 0 FROM station_area_metric WHERE region LIKE '%경기%'", Boolean.class)), "수도권 지표 미적재");
        var suwon = s.join(m.shareToken(), new JoinRequest("수원", new PrototypeRecommendationRequest.Origin(
                "수원역 앞", 37.2662, 127.0002), null, null, null, null, null), "z1");
        assertThat(suwon.participant().displayLocation()).startsWith("수원").endsWith("역 근처");
        var bupyeong = s.join(m.shareToken(), new JoinRequest("부평", null, station("부평"), null, null, null, null), "z2");
        assertThat(bupyeong.participant().displayLocation()).startsWith("부평");
        assertThatThrownBy(() -> s.delete(m.shareToken(), (String) null))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> s.get("nope", (String) null))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }
}
