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
 *   <li>작업은 메모리에만 둔다. DB 의 recommendation 테이블과 입력 스냅샷은 2단계(14.2)에서 붙인다.</li>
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

    /** GET 응답. result·error 는 끝났을 때만. */
    public record JobView(String jobId, String status, Method method, Progress progress, RecommendationResult result,
                          JobError error, Instant createdAt, Instant finishedAt) {
    }

    private static final class Job {
        final String id;
        final Method method;
        final Instant createdAt;
        volatile String status = "PENDING";
        volatile RecommendationProgress.Stage stage = RecommendationProgress.Stage.QUEUED;
        volatile int routesDone;
        volatile int routesTotal;
        volatile Instant startedAt;
        volatile Instant finishedAt;
        volatile RecommendationResult result;
        volatile JobError error;

        Job(String id, Method method, Instant createdAt) {
            this.id = id;
            this.method = method;
            this.createdAt = createdAt;
        }

        boolean finished() {
            return finishedAt != null;
        }

        JobView view() {
            return new JobView(id, status, method, new Progress(stage, routesDone, routesTotal), result, error,
                    createdAt, finishedAt);
        }
    }

    private final PrototypeRecommendationService service;
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor executor;
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    @Autowired
    public RecommendationJobService(PrototypeRecommendationService service) {
        this(service, Clock.systemUTC(), 2, 20);
    }

    RecommendationJobService(PrototypeRecommendationService service, Clock clock, int threads, int queue) {
        this.service = service;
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
        service.preflight(request);
        sweep();
        if (jobs.size() >= MAX_JOBS) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "추천 요청이 많아요. 잠시 후 다시 시도해 주세요.");
        }
        Job job = new Job(newId(), method, clock.instant());
        jobs.put(job.id, job);
        try {
            executor.execute(() -> run(job, request));
        } catch (RejectedExecutionException e) {
            jobs.remove(job.id);
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "추천 요청이 많아요. 잠시 후 다시 시도해 주세요.");
        }
        return job.view();
    }

    public JobView get(String jobId) {
        sweep();
        Job job = jobs.get(jobId);
        if (job == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "추천 작업을 찾을 수 없어요. 시간이 지나 지워졌을 수 있어요.");
        }
        return job.view();
    }

    private void run(Job job, PrototypeRecommendationRequest request) {
        if (job.finished()) {
            return;   // 대기 중에 시간 초과로 정리됨
        }
        job.startedAt = clock.instant();
        job.status = "RUNNING";
        RecommendationProgress progress = new RecommendationProgress() {
            @Override
            public void stage(Stage stage) {
                job.stage = stage;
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
                }
            }
            if (job.finished() && job.finishedAt.plus(RETENTION).isBefore(now)) {
                jobs.remove(job.id);
            }
        }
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
