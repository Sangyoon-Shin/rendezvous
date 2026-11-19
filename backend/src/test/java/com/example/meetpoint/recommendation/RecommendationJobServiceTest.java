package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.RecommendationJobService.JobView;
import com.example.meetpoint.recommendation.RecommendationJobService.Method;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** 추천 비동기 작업 (명세서 14장): 상태·진행률·시간 초과·보관 기간·동시 실행 제한. */
class RecommendationJobServiceTest {

    private static final PrototypeRecommendationRequest REQUEST = new PrototypeRecommendationRequest(
            Subpurpose.DINING_MEAL, List.of(new Participant("가", "S0", 60, null, null),
            new Participant("나", "S1", 60, null, null)));

    /** 움직일 수 있는 시계. */
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-11-19T00:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** 실제 계산 대신 진행을 알리고, 신호를 받으면 끝나는 가짜 서비스. */
    static final class FakeService extends PrototypeRecommendationService {
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch routing = new CountDownLatch(1);
        RuntimeException failWith;
        RuntimeException preflightError;
        Boolean lastMidpoint;

        FakeService() {
            super(null, null, null, new RecommendationProperties("서울", "kakao", 40, 4));
        }

        @Override
        public List<String> preflight(PrototypeRecommendationRequest request) {
            if (preflightError != null) {
                throw preflightError;
            }
            return List.of("역0역 근처", "역1역 근처");
        }

        @Override
        public RecommendationResult recommend(PrototypeRecommendationRequest request, boolean midpoint,
                                              RecommendationProgress progress) {
            lastMidpoint = midpoint;
            progress.stage(RecommendationProgress.Stage.ESTIMATING);
            progress.stage(RecommendationProgress.Stage.ROUTING);
            progress.routes(0, 3);
            progress.routes(2, 3);
            routing.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (failWith != null) {
                throw failWith;
            }
            progress.routes(3, 3);
            progress.stage(RecommendationProgress.Stage.PLACES);
            return new RecommendationResult("DONE", "DINING_MEAL", null, List.of(), null, null, List.of(), null, null);
        }
    }

    private final TestClock clock = new TestClock();
    private final FakeService fake = new FakeService();
    private final RecommendationJobService jobs = new RecommendationJobService(fake, null, clock, 1, 1);

    @Test
    void jobReportsProgressThenResult() throws Exception {
        JobView started = jobs.start(REQUEST, Method.MIDPOINT);
        assertThat(started.status()).isEqualTo("PENDING");
        assertThat(started.jobId()).hasSizeGreaterThanOrEqualTo(20);   // 추측 불가, 로그에서 가려지는 길이

        assertThat(fake.routing.await(5, TimeUnit.SECONDS)).isTrue();
        JobView running = jobs.get(started.jobId());
        assertThat(running.status()).isEqualTo("RUNNING");
        assertThat(running.progress().stage()).isEqualTo(RecommendationProgress.Stage.ROUTING);
        assertThat(running.progress().routesDone()).isEqualTo(2);
        assertThat(running.progress().routesTotal()).isEqualTo(3);
        assertThat(running.result()).isNull();

        fake.release.countDown();
        await().atMost(Duration.ofSeconds(5)).until(() -> jobs.get(started.jobId()).finishedAt() != null);
        JobView done = jobs.getPrototype(started.jobId());
        assertThat(done.status()).isEqualTo("DONE");
        assertThat(done.progress().stage()).isEqualTo(RecommendationProgress.Stage.DONE);
        assertThat(done.result()).isNotNull();
        assertThat(fake.lastMidpoint).isTrue();
    }

    @Test
    void prototypeLookupExcludesMeetingJobs() {
        fake.release.countDown();
        var ref = new RecommendationJobService.MeetingRef(10L, List.of(7L, 8L), List.of(1, 1));
        JobView started = jobs.start(REQUEST, Method.PURPOSE_FIT, ref);
        await().atMost(Duration.ofSeconds(5)).until(() -> jobs.get(started.jobId()).finishedAt() != null);

        assertThatThrownBy(() -> jobs.getPrototype(started.jobId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void snapshotKeepsLimitsAndSharedLabelsButNoCoordinatesOrNames() {
        var req = new PrototypeRecommendationRequest(Subpurpose.CAFE_TALK, List.of(
                new Participant("민수", new PrototypeRecommendationRequest.Origin("우리집 아파트 101동", 37.5512, 126.9881),
                        null, 45, 1, 10),
                new Participant("지은", "G0001", 60, null, null)));
        var snap = RecommendationJobService.snapshot(req, List.of("시청역 근처", "강남역 근처"));
        String text = snap.toString();
        assertThat(text).contains("CAFE_TALK", "시청역 근처", "강남역 근처", "maxTravelMinutes=45", "maxWalkingMinutes=10");
        assertThat(text).doesNotContain("민수", "지은", "우리집", "37.5512", "126.9881", "G0001");
        assertThat(snap.get("coordinatesStored")).isEqualTo(false);
    }

    @Test
    void inputErrorsAreReportedImmediatelyWithoutJob() {
        fake.preflightError = new BusinessException(ErrorCode.INVALID_INPUT, "범위 밖");
        assertThatThrownBy(() -> jobs.start(REQUEST, Method.PURPOSE_FIT)).isInstanceOf(BusinessException.class);
    }

    @Test
    void failureInsideJobBecomesFailedStatus() {
        fake.failWith = new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "카카오 장애");
        fake.release.countDown();
        JobView started = jobs.start(REQUEST, Method.PURPOSE_FIT);
        await().atMost(Duration.ofSeconds(5)).until(() -> jobs.get(started.jobId()).finishedAt() != null);
        JobView done = jobs.get(started.jobId());
        assertThat(done.status()).isEqualTo("FAILED");
        assertThat(done.error().code()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(done.error().message()).isEqualTo("카카오 장애");
    }

    @Test
    void longRunningJobTimesOutAndLateResultIsDiscarded() throws Exception {
        JobView started = jobs.start(REQUEST, Method.PURPOSE_FIT);
        assertThat(fake.routing.await(5, TimeUnit.SECONDS)).isTrue();
        clock.now = clock.now.plus(Duration.ofMinutes(6));
        JobView timedOut = jobs.get(started.jobId());
        assertThat(timedOut.status()).isEqualTo("FAILED");
        assertThat(timedOut.error().code()).isEqualTo("TIMEOUT");

        fake.release.countDown();
        Thread.sleep(200);
        assertThat(jobs.get(started.jobId()).status()).isEqualTo("FAILED");
    }

    @Test
    void finishedJobsAreForgottenAfterRetention() {
        fake.release.countDown();
        JobView started = jobs.start(REQUEST, Method.PURPOSE_FIT);
        await().atMost(Duration.ofSeconds(5)).until(() -> jobs.get(started.jobId()).finishedAt() != null);
        clock.now = clock.now.plus(Duration.ofMinutes(31));
        assertThatThrownBy(() -> jobs.get(started.jobId()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void tooManyQueuedJobsAreRejected() throws Exception {
        jobs.start(REQUEST, Method.PURPOSE_FIT);              // 실행 중 (스레드 1개)
        assertThat(fake.routing.await(5, TimeUnit.SECONDS)).isTrue();
        jobs.start(REQUEST, Method.PURPOSE_FIT);              // 대기열 1칸
        assertThatThrownBy(() -> jobs.start(REQUEST, Method.PURPOSE_FIT))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        fake.release.countDown();
    }
}
