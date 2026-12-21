package com.example.meetpoint.recommendation;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import jakarta.annotation.PreDestroy;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 추천 비동기 작업 (명세서 14장, 1단계 프로토타입 범위).
 *
 * <ul>
 *   <li>진행·전체 결과는 메모리에, 우리가 계산한 값(상태·버전·입력 스냅샷·후보·지표)은 DB 에 남긴다 (14.2, D-28).
 *       카카오에서 받은 경로·시간·가게는 약관 확인 전이라 메모리에만 있다 (17.4).</li>
 *   <li>메모리 결과가 지워진 뒤(30분, 서버 재시작)에는 DB 요약과 안내를 돌려준다.</li>
 *   <li>작업 id 는 추측할 수 없는 난수 (1단계에는 토큰이 없어서 id 가 곧 조회 권한).</li>
 *   <li>입력(출발 좌표 포함)은 계산이 끝나면 놓아 준다. 결과에는 좌표가 없다 (15.2).</li>
 *   <li>RUNNING 이 5분을 넘으면 FAILED(TIMEOUT), 끝난 작업은 30분 뒤 지운다 (14.3).</li>
 *   <li>동시 실행 2개, 대기 20개. 넘치면 503 (16.3 동시 실행 제한).</li>
 * </ul>
 */
@Service
public class RecommendationJobService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationJobService.class);
    static final Duration RUNNING_TIMEOUT = Duration.ofMinutes(5);
    static final Duration RETENTION = Duration.ofMinutes(30);
    static final int MAX_JOBS = 200;

    public enum Method { PURPOSE_FIT, MIDPOINT }

    public record Progress(RecommendationProgress.Stage stage, int routesDone, int routesTotal) {
    }

    public record JobError(String code, String message) {
    }

    /**
     * GET 응답. result·error 는 끝났을 때만.
     * history 는 메모리 결과가 없어 DB 기록만 돌려줄 때 (그때 result 는 null, notice 에 이유).
     */
    public record JobView(String jobId, String status, Method method, Progress progress, RecommendationResult result,
                          JobError error, Instant createdAt, Instant finishedAt,
                          RecommendationHistoryRepository.StoredRecommendation history, String notice,
                          Boolean stale,
                          @com.fasterxml.jackson.annotation.JsonIgnore Long meetingId,
                          @com.fasterxml.jackson.annotation.JsonIgnore Map<Long, Integer> participantVersions) {

        /** 모임 화면용: 입력이 바뀌었는지 (명세서 14.3 stale) 와 다른 사람 경로 상세를 가린 결과로 바꾼다. */
        public JobView withMeetingView(Boolean stale, RecommendationResult filtered) {
            return new JobView(jobId, status, method, progress, filtered, error, createdAt, finishedAt, history, notice,
                    stale, meetingId, participantVersions);
        }
    }

    /**
     * 모임 추천 작업의 출처 (명세서 14.2 입력 스냅샷: 참여자 id·버전).
     *
     * @param participantIds 요청 참여자 순서대로
     * @param versions       같은 순서의 참여자 정보 버전 (좌표·제한·선호가 바뀌면 올라감)
     */
    public record MeetingRef(long meetingId, List<Long> participantIds, List<Integer> versions) {

        Map<Long, Integer> versionMap() {
            Map<Long, Integer> m = new java.util.LinkedHashMap<>();
            for (int i = 0; i < participantIds.size(); i++) {
                m.put(participantIds.get(i), versions.get(i));
            }
            return m;
        }
    }

    static final String EXPIRED_NOTICE = "경로와 가게 정보는 외부 서비스 약관 확인 전이라 저장하지 않아요. "
            + "후보 역과 점수만 남아 있어요. 같은 조건으로 다시 추천받아 주세요.";

    private static final class Job {
        final String id;
        final Method method;
        final Instant createdAt;
        final MeetingRef meeting;   // null 이면 프로토타입 작업
        volatile String status = "PENDING";
        volatile RecommendationProgress.Stage stage = RecommendationProgress.Stage.QUEUED;
        volatile int routesDone;
        volatile int routesTotal;
        volatile Instant startedAt;
        volatile Instant finishedAt;
        volatile RecommendationResult result;
        volatile JobError error;

        Job(String id, Method method, Instant createdAt, MeetingRef meeting) {
            this.id = id;
            this.method = method;
            this.createdAt = createdAt;
            this.meeting = meeting;
        }

        boolean finished() {
            return finishedAt != null;
        }

        JobView view() {
            return new JobView(id, status, method, new Progress(stage, routesDone, routesTotal), result, error,
                    createdAt, finishedAt, null, null, null, meeting == null ? null : meeting.meetingId(),
                    meeting == null ? null : meeting.versionMap());
        }
    }

    private final PrototypeRecommendationService service;
    private final RecommendationHistoryRepository history;   // null 이면 기록하지 않음 (단위 테스트)
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor executor;
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    @Autowired
    public RecommendationJobService(PrototypeRecommendationService service, RecommendationHistoryRepository history) {
        this(service, history, Clock.systemUTC(), 2, 20);
    }

    RecommendationJobService(PrototypeRecommendationService service, RecommendationHistoryRepository history,
                             Clock clock, int threads, int queue) {
        this.service = service;
        this.history = history;
        this.clock = clock;
        this.executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queue), r -> {
                    Thread t = new Thread(r, "recommendation-job");
                    t.setDaemon(true);
                    return t;
                });
    }

    /** 바로 알 수 있는 입력 오류는 여기서 400/503 으로 낸다. 통과하면 작업 id 를 돌려준다. */
    public JobView start(PrototypeRecommendationRequest request, Method method) {
        return start(request, method, null);
    }

    private final Object meetingLock = new Object();

    /**
     * 모임 추천: 같은 모임에 대기·실행 중인 작업이 있으면 새로 만들지 않고 그 작업을 돌려준다 (명세서 14.3).
     * DB 의 부분 유일 인덱스(모임당 활성 작업 1개)가 마지막 안전장치다.
     */
    public JobView start(PrototypeRecommendationRequest request, Method method, MeetingRef meeting) {
        if (meeting == null) {
            return create(request, method, null);
        }
        synchronized (meetingLock) {
            sweep();
            for (Job j : jobs.values()) {
                if (j.meeting != null && j.meeting.meetingId() == meeting.meetingId() && !j.finished()) {
                    return j.view();
                }
            }
            return create(request, method, meeting);
        }
    }

    private JobView create(PrototypeRecommendationRequest request, Method method, MeetingRef meeting) {
        List<String> near = service.preflight(request);
        sweep();
        if (jobs.size() >= MAX_JOBS) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "추천 요청이 많아요. 잠시 후 다시 시도해 주세요.");
        }
        Job job = new Job(newId(), method, clock.instant(), meeting);
        jobs.put(job.id, job);
        if (history != null) {
            history.create(job.id, method.name(), request.subpurposeCode().name(), snapshot(request, near, meeting),
                    job.createdAt, meeting == null ? null : meeting.meetingId());
        }
        // 접수 시점 상태(PENDING)를 실행 전에 떠 둔다. 실행 뒤에 view() 를 부르면 작업 스레드가 먼저 돌아
        // RUNNING 이 돌아오는 경합이 생긴다 (12-21 CI 에서 간헐 실패). 진행 상태는 get() 으로 본다.
        JobView accepted = job.view();
        try {
            executor.execute(() -> run(job, request));
        } catch (RejectedExecutionException e) {
            jobs.remove(job.id);
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "추천 요청이 많아요. 잠시 후 다시 시도해 주세요.");
        }
        return accepted;
    }

    /** 모임 결과는 공유권한과 경로 공개 범위를 확인하는 모임 조회로만 제공한다. */
    public JobView getPrototype(String jobId) {
        JobView job = get(jobId);
        if (job.meetingId() != null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "추천 작업을 찾을 수 없어요.");
        }
        return job;
    }

    public JobView get(String jobId) {
        sweep();
        Job job = jobs.get(jobId);
        if (job != null) {
            return job.view();
        }
        return (history == null ? java.util.Optional.<RecommendationHistoryRepository.StoredRecommendation>empty()
                : history.find(jobId))
                .map(h -> new JobView(h.id(), h.status(), Method.valueOf(h.method()),
                        new Progress(RecommendationProgress.Stage.valueOf(h.stage()), 0, 0), null,
                        h.errorCode() == null ? null : new JobError(h.errorCode(), h.errorMessage()),
                        h.createdAt(), h.finishedAt(), h, h.finishedAt() == null ? null : EXPIRED_NOTICE, null,
                        h.meetingId(), versionsFromSnapshot(h.inputSnapshot())))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "추천 작업을 찾을 수 없어요."));
    }

    private void run(Job job, PrototypeRecommendationRequest request) {
        if (job.finished()) {
            return;   // 대기 중에 시간 초과로 정리됨
        }
        job.startedAt = clock.instant();
        job.status = "RUNNING";
        if (history != null) {
            history.markRunning(job.id, job.startedAt);
        }
        List<RecommendationProgress.CandidateOutcome> outcomes = new java.util.concurrent.CopyOnWriteArrayList<>();
        RecommendationProgress progress = new RecommendationProgress() {
            @Override
            public void stage(Stage stage) {
                if (job.stage != stage && history != null) {
                    history.updateStage(job.id, stage.name());
                }
                job.stage = stage;
            }

            @Override
            public void candidates(List<CandidateOutcome> list) {
                outcomes.addAll(list);
            }

            @Override
            public synchronized void routes(int done, int total) {
                job.routesTotal = total;
                job.routesDone = Math.max(job.routesDone, done);
            }
        };
        RecommendationResult result = null;
        JobError error = null;
        try {
            result = service.recommend(request, job.method == Method.MIDPOINT, progress);
        } catch (BusinessException e) {
            error = new JobError(e.errorCode().name(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("Recommendation job failed", e);
            error = new JobError(ErrorCode.INTERNAL_ERROR.name(), ErrorCode.INTERNAL_ERROR.defaultMessage());
        }
        synchronized (job) {
            if (job.finished()) {
                return;   // 이미 시간 초과로 끝난 작업: 늦게 나온 결과는 버린다
            }
            job.result = result;
            job.error = error;
            job.status = error != null ? "FAILED" : result.status();
            job.stage = RecommendationProgress.Stage.DONE;
            job.finishedAt = clock.instant();
        }
        if (history != null) {
            history.finish(job.id, job.status, error == null ? null : error.code(), error == null ? null : error.message(),
                    result, outcomes, job.finishedAt);
        }
        log.info("Recommendation job finished: method={}, status={}", job.method, job.status);
    }

    /** 오래 도는 작업은 실패로, 오래된 결과는 삭제. */
    void sweep() {
        Instant now = clock.instant();
        for (Job job : jobs.values()) {
            synchronized (job) {
                Instant since = job.startedAt != null ? job.startedAt : job.createdAt;
                if (!job.finished() && since.plus(RUNNING_TIMEOUT).isBefore(now)) {
                    job.status = "FAILED";
                    job.error = new JobError("TIMEOUT", "추천 계산이 5분 안에 끝나지 않았어요. 다시 시도해 주세요.");
                    job.stage = RecommendationProgress.Stage.DONE;
                    job.finishedAt = now;
                    if (history != null) {
                        history.markTimedOut(job.id, job.error.message(), now);
                    }
                }
            }
            if (job.finished() && job.finishedAt.plus(RETENTION).isBefore(now)) {
                jobs.remove(job.id);
            }
        }
    }

    /**
     * 입력 스냅샷 (명세서 14.2): 목적, 참여자 번호, 공유용 위치 표시("○○역 근처"), 출발지 종류, 제한 조건.
     * 출발 좌표·이름·장소 이름은 넣지 않는다 (15.2). 1단계는 참여자 id·location_version 이 없어 번호로 대신한다.
     */
    static Map<String, Object> snapshot(PrototypeRecommendationRequest request, List<String> near) {
        return snapshot(request, near, null);
    }

    /** 스냅샷의 참여자 id → 버전 (모임 작업만). */
    @SuppressWarnings("unchecked")
    static Map<Long, Integer> versionsFromSnapshot(Map<String, Object> snapshot) {
        Object ps = snapshot == null ? null : snapshot.get("participants");
        if (!(ps instanceof List<?> list)) {
            return null;
        }
        Map<Long, Integer> m = new java.util.LinkedHashMap<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> p && p.get("participantId") instanceof Number id
                    && p.get("version") instanceof Number v) {
                m.put(id.longValue(), v.intValue());
            }
        }
        return m.isEmpty() ? null : m;
    }

    static Map<String, Object> snapshot(PrototypeRecommendationRequest request, List<String> near, MeetingRef meeting) {
        List<Map<String, Object>> participants = new java.util.ArrayList<>();
        for (int i = 0; i < request.participants().size(); i++) {
            var p = request.participants().get(i);
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("participantNumber", i + 1);
            if (meeting != null) {
                m.put("participantId", meeting.participantIds().get(i));   // 이름·좌표 대신 id 와 버전 (14.2)
                m.put("version", meeting.versions().get(i));
            }
            m.put("originNear", near.get(i));
            m.put("originKind", p.origin() != null ? "PLACE_OR_STATION" : "STATION_ID");
            m.put("maxTravelMinutes", p.travelLimit());
            m.put("maxTransfers", p.maxTransfers());
            m.put("maxWalkingMinutes", p.maxWalkingMinutes());
            m.put("preference", p.preferenceOrDefault().name());
            participants.add(m);
        }
        Map<String, Object> s = new java.util.LinkedHashMap<>();
        s.put("subpurposeCode", request.subpurposeCode().name());
        if (request.customPurpose() != null) {
            // 직접 입력 목적 (D-40): 원문·검색어는 남기지 않고 해석 방식과 테마 코드만
            Map<String, Object> c = new java.util.LinkedHashMap<>();
            c.put("themeCode", request.customPurpose().themeCode());
            c.put("source", request.customPurpose().source());
            s.put("customPurpose", c);
        }
        s.put("participants", participants);
        if (!request.excluded().isEmpty()) {
            s.put("excludeStationIds", request.excluded());   // D-57: 재현용 (역 id 만, 개인정보 아님)
        }
        s.put("coordinatesStored", false);
        return s;
    }

    private String newId() {
        byte[] bytes = new byte[18];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);   // 24자, 로그에서는 가려진다
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
