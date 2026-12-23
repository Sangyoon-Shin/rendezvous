package com.example.meetpoint.departure;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.meeting.MeetingRepository.Location;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.recommendation.GraphRoutes;
import com.example.meetpoint.recommendation.Origins;
import com.example.meetpoint.recommendation.RecommendationJobService;
import com.example.meetpoint.recommendation.RecommendationJobService.JobView;
import com.example.meetpoint.recommendation.RecommendationProperties;
import com.example.meetpoint.recommendation.WalkCourses;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Card;
import com.example.meetpoint.transit.client.KakaoTransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 확정 장소까지 사람별 이동 시간 (specs/006-departure-time research R1, D-82). DB 에 저장하지 않는다 (명세서 17.4).
 * <ol>
 *   <li>확정한 추천 작업이 아직 메모리에 있으면(30분) 그 카드의 값 — 외부 호출 0</li>
 *   <li>없으면 카카오 경로를 사람마다 1회 조회하고 결과 분만 메모리 캐시 30분 [가설]</li>
 *   <li>카카오 오늘 한도가 찼으면 그 사람은 버스와 지하철 노선망 추정 (estimated 표시, D-109 · D-110). 한도가 풀리면 다시 조회하게 5분만 캐시</li>
 *   <li>추정 모드(TRANSIT_PROVIDER=estimate)면 그 추천 기록의 추정 시간 (estimated 표시)</li>
 * </ol>
 * 로그에는 모임 id 와 출처 · 개수만 남긴다.
 */
@Component
public class TravelTimes {

    private static final Logger log = LoggerFactory.getLogger(TravelTimes.class);
    static final Duration CACHE_TTL = Duration.ofMinutes(30);
    static final Duration FAILURE_TTL = Duration.ofMinutes(5);

    public enum Status { OK, NO_ORIGIN, ROUTE_FAILED }

    public enum Source { RECOMMENDATION, ROUTE, ESTIMATE }

    /** @param minutes OK 일 때 이동 분 */
    public record Travel(Status status, Integer minutes, boolean estimated) {
        static Travel ok(int minutes, boolean estimated) {
            return new Travel(Status.OK, minutes, estimated);
        }

        static final Travel NO_ORIGIN = new Travel(Status.NO_ORIGIN, null, false);
        static final Travel FAILED = new Travel(Status.ROUTE_FAILED, null, false);
    }

    /** @param routeCalls 이번에 실제로 한 경로 조회 수 (캐시 적중은 세지 않음) */
    public record Lookup(Map<Long, Travel> byParticipant, Source source, int routeCalls) {
    }

    record Key(long meetingId, long participantId, int version, String stationId) {
    }

    private record Entry(Travel travel, Instant expires) {
    }

    private final RecommendationJobService jobs;
    private final DepartureRepository repo;
    private final StationDataRepository stations;
    private final Supplier<TransitRouteClient> routes;
    private final boolean estimateOnly;
    private final Clock clock;
    private final Map<Key, Entry> cache = new ConcurrentHashMap<>();
    private final Object[] locks = Stream.generate(Object::new).limit(64).toArray();

    @Autowired
    public TravelTimes(RecommendationJobService jobs, DepartureRepository repo, StationDataRepository stations,
                       KakaoTransitRouteClient kakao, RecommendationProperties props) {
        this(jobs, repo, stations, () -> kakao.configured() ? kakao : null, props.estimateOnly(), Clock.systemUTC());
    }

    TravelTimes(RecommendationJobService jobs, DepartureRepository repo, StationDataRepository stations,
                Supplier<TransitRouteClient> routes, boolean estimateOnly, Clock clock) {
        this.jobs = jobs;
        this.repo = repo;
        this.stations = stations;
        this.routes = routes;
        this.estimateOnly = estimateOnly;
        this.clock = clock;
    }

    /**
     * @param beforeRoute 실제 경로 조회 직전에 한 번 부른다 (요청 제한 확인)
     */
    public Lookup lookup(long meetingId, String recommendationId, String stationId, String stationName,
                         List<Participant> people, Map<Long, Location> locations, Runnable beforeRoute) {
        Map<Long, Travel> out = new LinkedHashMap<>();
        Map<String, Travel> fromJob = fromRecommendation(recommendationId, stationId, people);
        Source source = Source.RECOMMENDATION;
        List<Participant> rest = people.stream().filter(p -> {
            Travel t = fromJob.get(p.nickname());
            if (t != null) {
                out.put(p.id(), t);
                return false;
            }
            return true;
        }).toList();
        int calls = 0;
        if (!rest.isEmpty()) {
            if (estimateOnly) {
                source = Source.ESTIMATE;
                Map<Long, Double> est = recommendationId == null ? Map.of()
                        : repo.estimatedMinutes(recommendationId, stationId).orElse(Map.of());
                for (Participant p : rest) {
                    Double m = est.get(p.id());
                    out.put(p.id(), m == null ? Travel.FAILED : Travel.ok((int) Math.round(m), true));
                }
            } else {
                source = Source.ROUTE;
                // 출발 시각과 경로 지도가 동시에 물어도 카카오 조회는 한 번만: 뒤에 온 쪽은 캐시를 쓴다
                synchronized (locks[(int) (meetingId % locks.length)]) {
                    calls = byRoute(meetingId, stationId, stationName, rest, locations, beforeRoute, out);
                }
                if (rest.stream().anyMatch(p -> out.get(p.id()).estimated())) {
                    source = Source.ESTIMATE;
                }
            }
        }
        // 참여 순서 유지
        Map<Long, Travel> ordered = new LinkedHashMap<>();
        people.forEach(p -> ordered.put(p.id(), out.get(p.id())));
        log.info("departure travel meeting={} source={} people={} routeCalls={}", meetingId, source, people.size(), calls);
        return new Lookup(ordered, source, calls);
    }

    /** 메모리의 확정 추천 결과에서 그 장소 카드의 참여자별 시간. 실행 뒤 출발지를 바꾼 사람은 빼고 돌려준다. */
    private Map<String, Travel> fromRecommendation(String recommendationId, String stationId, List<Participant> people) {
        if (recommendationId == null) {
            return Map.of();
        }
        JobView job;
        try {
            job = jobs.get(recommendationId);
        } catch (RuntimeException e) {
            return Map.of();
        }
        Optional<Card> card = card(job.result(), stationId);
        if (card.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> versions = job.participantVersions() == null ? Map.of() : job.participantVersions();
        boolean estimated = card.get().travel() != null && card.get().travel().estimated();
        Map<String, Travel> out = new HashMap<>();
        for (Participant p : people) {
            if (!Integer.valueOf(p.version()).equals(versions.get(p.id()))) {
                continue;   // 실행 뒤 출발지 · 조건이 바뀜
            }
            card.get().participants().stream().filter(t -> t.nickname().equals(p.nickname())).findFirst()
                    .ifPresent(t -> out.put(p.nickname(), Travel.ok(t.durationMinutes(), estimated)));
        }
        return out;
    }

    /** 추천 결과가 아직 메모리에 있고 그 뒤로 참여자가 하나도 안 바뀌었을 때만, 그 장소 카드 그대로. */
    Optional<Card> liveCard(String recommendationId, String stationId, List<Participant> people) {
        JobView job;
        try {
            job = recommendationId == null ? null : jobs.get(recommendationId);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (job == null || job.participantVersions() == null || !job.participantVersions().equals(versions(people))) {
            return Optional.empty();
        }
        return card(job.result(), stationId);
    }

    static Map<Long, Integer> versions(List<Participant> people) {
        Map<Long, Integer> m = new HashMap<>();
        people.forEach(p -> m.put(p.id(), p.version()));
        return m;
    }

    private static Optional<Card> card(RecommendationResult r, String stationId) {
        if (r == null || r.recommendations() == null) {
            return Optional.empty();
        }
        // 화면에 보인 순서대로: 균형 추천이 있으면 그 카드를 먼저 쓴다
        return Stream.of(r.balancedRecommendations(), r.recommendations(), r.nearbyRecommendations())
                .filter(java.util.Objects::nonNull).flatMap(java.util.Collection::stream)
                .filter(c -> stationId.equals(c.candidateAreaId())).findFirst();
    }

    private int byRoute(long meetingId, String stationId, String stationName, List<Participant> rest,
                        Map<Long, Location> locations, Runnable beforeRoute, Map<Long, Travel> out) {
        double[] dest = destination(stationId, stationName);
        TransitRouteClient client = routes.get();
        Instant now = clock.instant();
        cache.values().removeIf(e -> e.expires().isBefore(now));
        int calls = 0;
        boolean checked = false;
        for (Participant p : rest) {
            Location loc = locations.get(p.id());
            if (loc == null) {
                out.put(p.id(), Travel.NO_ORIGIN);
                continue;
            }
            Key key = new Key(meetingId, p.id(), p.version(), stationId);
            Entry hit = cache.get(key);
            if (hit != null) {
                out.put(p.id(), hit.travel());
                continue;
            }
            if (client == null || dest == null) {
                out.put(p.id(), Travel.FAILED);
                continue;
            }
            if (!checked) {
                beforeRoute.run();
                checked = true;
            }
            Travel t;
            try {
                RouteResult res = client.route(loc.lat(), loc.lng(), dest[0], dest[1]);
                if (res.status() == TransitRouteClient.Status.QUOTA_EXCEEDED) {
                    t = estimate(p, loc, stationId, stationName);
                } else {
                    calls++;
                    t = res.ok() && res.minutes() != null ? Travel.ok(res.minutes(), false) : Travel.FAILED;
                }
            } catch (RuntimeException e) {
                calls++;
                t = Travel.FAILED;
            }
            boolean real = t.status() == Status.OK && !t.estimated();
            cache.put(key, new Entry(t, now.plus(real ? CACHE_TTL : FAILURE_TTL)));
            out.put(p.id(), t);
        }
        return calls;
    }

    /** 지금 출발지에서 확정 장소까지 노선망 추정. 확정 화면의 경로 선({@code DepartureService.drawnCard})과 같은 값. */
    private Travel estimate(Participant p, Location loc, String stationId, String stationName) {
        StationData data = stations.get();
        StationArea station = data.area(stationId);
        if (station == null) {
            return Travel.FAILED;
        }
        try {
            GraphRoutes.Route r = GraphRoutes.route(data, Origins.resolve(p.nickname(), loc.lat(), loc.lng(), data),
                    arrival(station, stationName));
            return r == null ? Travel.FAILED : Travel.ok(r.minutes(), true);
        } catch (BusinessException e) {
            return Travel.FAILED;   // 추천 범위 밖
        }
    }

    /** 도착점을 산책 코스 만남 지점으로 옮긴 역. 산책 코스가 아니면 그대로 (상권 중심). */
    static StationArea arrival(StationArea station, String stationName) {
        RecommendationResult.ArrivalPoint walk = WalkCourses.confirmedArrival(station.id(), stationName);
        return walk == null ? station : new StationArea(station.id(), station.name(), station.lines(),
                station.lat(), station.lon(), station.address(), station.metrics(), walk.lat(), walk.lng(),
                Origins.walkMinutes(StationArea.distanceMeters(station.lat(), station.lon(), walk.lat(), walk.lng())));
    }

    /** 확정 장소 도착점: 산책 코스 만남 지점이면 그곳, 아니면 추천과 같은 상권 중심(없으면 역). */
    private double[] destination(String stationId, String stationName) {
        RecommendationResult.ArrivalPoint walk = WalkCourses.confirmedArrival(stationId, stationName);
        if (walk != null) {
            return new double[] {walk.lat(), walk.lng()};
        }
        StationArea area = stations.get().area(stationId);
        return area == null ? null : new double[] {area.destLat(), area.destLon()};
    }

    /** 시험용: 캐시 크기 */
    int cacheSize() {
        return cache.size();
    }
}
