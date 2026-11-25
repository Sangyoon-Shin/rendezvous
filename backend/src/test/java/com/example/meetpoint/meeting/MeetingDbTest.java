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
                new RecommendationProperties("서울", "kakao", 40, 4));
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
        assertThat(b.participant().maxTravelMinutes()).isEqualTo(60);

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
        assertThat(travels.get(1).legs()).isNull();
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
        int purged = repo.purgeExpiredLocations(Instant.now().plus(Duration.ofDays(15)));
        assertThat(purged).isGreaterThanOrEqualTo(2);
        assertThat(s.get(m.shareToken(), null).participants()).allSatisfy(p -> assertThat(p.hasLocation()).isFalse());
        assertThatThrownBy(() -> s.recommend(m.shareToken(), bearer(m.hostToken()),
                RecommendationJobService.Method.PURPOSE_FIT))
                .satisfies(e -> assertThat(e.getMessage()).contains("출발지가 없어요"));

        // 주최자가 모임 삭제 → 전부 사라짐
        s.delete(m.shareToken(), bearer(m.hostToken()));
        assertThatThrownBy(() -> s.get(m.shareToken(), null))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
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
        assertThat(m.meeting().customPurpose().message()).isEqualTo("고깃집 · 식사 기준으로 찾을게요.");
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
        assertThat(s.get(m.shareToken(), null).customPurpose()).isNull();
        s.update(m.shareToken(), bearer(m.hostToken()), new MeetingDtos.UpdateMeetingRequest(Subpurpose.CAFE_TALK, null,
                new PrototypeRecommendationRequest.CustomPurpose("unknown", "독서실", "LLM")));
        var view = s.get(m.shareToken(), null).customPurpose();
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
        assertThat(asB).allSatisfy(t -> assertThat(t.legs()).isNotEmpty());
        // A: 본인만 (B 는 동의 안 함)
        var asA = s.recommendation(job.jobId(), m.shareToken(), bearer(a.participantToken()))
                .result().recommendations().get(0).participants();
        assertThat(asA.get(0).legs()).isNotEmpty();
        assertThat(asA.get(1).legs()).isNull();
        // 공유 링크만: 아무 경로도 안 보임
        assertThat(s.recommendation(job.jobId(), m.shareToken(), null).result().recommendations().get(0)
                .participants()).allSatisfy(t -> assertThat(t.legs()).isNull());

        // 공개 철회: 바로 가려지고, 추천 입력이 아니므로 stale 아님
        s.updateParticipant(a.participant().id(), bearer(a.participantToken()),
                new UpdateParticipantRequest(null, null, null, null, null, null, null, null, null, false));
        var after = s.recommendation(job.jobId(), m.shareToken(), bearer(b.participantToken()));
        assertThat(after.stale()).isFalse();
        assertThat(after.result().recommendations().get(0).participants().get(0).legs()).isNull();
    }

    @Test
    void outsideRegionAndMissingTokensAreRejected() {
        MeetingService s = service();
        var m = s.create(new CreateMeetingRequest(Subpurpose.CAFE_TALK, null), "10.0.0.9");
        created.add(m.shareToken());
        assertThatThrownBy(() -> s.join(m.shareToken(), new JoinRequest("부산", new PrototypeRecommendationRequest.Origin(
                "해운대", 35.1587, 129.1604), null, null, null, null, null), "z"))
                .satisfies(e -> assertThat(e.getMessage()).contains("추천 범위"));
        assertThatThrownBy(() -> s.delete(m.shareToken(), null))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> s.get("nope", null))
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }
}
