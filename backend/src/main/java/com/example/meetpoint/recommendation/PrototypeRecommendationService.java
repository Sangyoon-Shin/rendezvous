package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.location.PlaceSearchClient;
import com.example.meetpoint.location.PlaceSearchClient.Place;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.purpose.Subpurpose.Visit;
import com.example.meetpoint.recommendation.RecommendationRules.Estimated;
import com.example.meetpoint.recommendation.RecommendationRules.Passed;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Card;
import com.example.meetpoint.recommendation.dto.RecommendationResult.ParticipantTravel;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Warning;
import com.example.meetpoint.transit.client.KakaoTransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 1단계 프로토타입 추천 (동기, 명세서 v2.5 21.2 1단계).
 *
 * <ol>
 *   <li>참여자별 다중 출발점 다익스트라로 추정 이동시간 → 각자 제한 + 15분 안의 후보 (8.1)</li>
 *   <li>축소: 0.6 × 추정 교통 + 0.4 × 목적 적합도, 1km 간격, floor(40 / 참여자 수) 이하 최대 8곳 (8.4)</li>
 *   <li>실제 경로 조회 (카카오, 최단) → 참여자별 제한 판정 (10.0, 10.5)</li>
 *   <li>Rank = A 순, 5점 이내는 t_max 작은 쪽, 1km 간격, 최대 3곳 (10.0, 10.8)</li>
 *   <li>이점 문구와 실제 방문 후보 (10.11)</li>
 * </ol>
 *
 * 로그에는 참여자 이름·출발역을 남기지 않는다.
 */
@Service
public class PrototypeRecommendationService {

    private static final Logger log = LoggerFactory.getLogger(PrototypeRecommendationService.class);
    private static final int PLACE_RADIUS_METERS = 500;
    private static final int MAX_VISITS = 5;
    private static final List<String> UNVERIFIED = List.of("openingHours", "reservation");

    private final StationDataRepository repository;
    private final KakaoTransitRouteClient kakaoRoutes;
    private final PlaceSearchClient places;
    private final RecommendationProperties props;

    public PrototypeRecommendationService(StationDataRepository repository, KakaoTransitRouteClient kakaoRoutes,
                                          PlaceSearchClient places, RecommendationProperties props) {
        this.repository = repository;
        this.kakaoRoutes = kakaoRoutes;
        this.places = places;
        this.props = props;
    }

    /** 출발·후보로 고를 수 있는 역 (테스트 범위). */
    public List<StationArea> stations() {
        StationData data = repository.get();
        return data.all().stream().filter(data::inRegion).filter(StationArea::hasMetrics)
                .sorted(java.util.Comparator.comparing(StationArea::name)).toList();
    }

    public RecommendationResult recommend(PrototypeRecommendationRequest request) {
        StationData data = repository.get();
        return recommend(request, data, routeClient());
    }

    public RecommendationResult recommendMidpoint(PrototypeRecommendationRequest request) {
        return recommend(request, repository.get(), routeClient(), true);
    }

    /** @param routeClient null 이면 추정 모드 (지하철 그래프 시간, 외부 호출 없음) */
    RecommendationResult recommend(PrototypeRecommendationRequest request, StationData data,
                                   TransitRouteClient routeClient) {
        return recommend(request, data, routeClient, false);
    }

    RecommendationResult recommend(PrototypeRecommendationRequest request, StationData data,
                                   TransitRouteClient routeClient, boolean midpoint) {
        boolean estimated = routeClient == null;
        Subpurpose purpose = request.subpurposeCode();
        List<Participant> ps = request.participants();
        int n = ps.size();
        int[] limits = ps.stream().mapToInt(Participant::travelLimit).toArray();
        List<StationArea> origins = new ArrayList<>();
        for (Participant p : ps) {
            StationArea o = data.area(p.originStationId());
            if (o == null || !data.inRegion(o)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT,
                        "출발역을 찾을 수 없습니다 (1단계 테스트 범위: " + data.region() + "): " + p.originStationId());
            }
            origins.add(o);
        }
        List<Warning> warnings = new ArrayList<>();
        if (estimated) {
            warnings.add(new Warning("TRAVEL_ESTIMATED",
                    "이동시간은 지하철 그래프 추정값입니다 (TRANSIT_PROVIDER=estimate). 실제와 다를 수 있어요.", null));
        }

        // 1~2. 추정과 축소
        List<Map<String, SubwayGraph.Reach>> reaches = origins.stream()
                .map(o -> data.graph().reachFrom(o.id())).toList();
        List<Estimated> estimates = new ArrayList<>();
        List<StationArea> candidates = midpoint ? List.of(midpointStation(data, origins)) : List.copyOf(data.all());
        for (StationArea a : candidates) {
            if (!midpoint && (!data.inRegion(a) || !a.hasMetrics() || !RecommendationRules.meetsPurpose(a, purpose))) {
                continue;
            }
            double[] est = new double[n];
            boolean reachable = true;
            for (int i = 0; i < n; i++) {
                SubwayGraph.Reach r = reaches.get(i).get(a.id());
                if (r == null && (!midpoint || estimated)) {
                    reachable = false;
                    break;
                }
                est[i] = a.id().equals(origins.get(i).id()) ? 0
                        : r == null ? Double.NaN : r.minutes() + RecommendationRules.WAIT_MINUTES;
            }
            if (reachable) {
                estimates.add(new Estimated(a, est, RecommendationRules.activityScore(a, purpose)));
            }
        }
        int size = RecommendationRules.shortlistSize(n, props.routeBudget());
        List<Estimated> shortlist = midpoint ? estimates : RecommendationRules.shortlist(estimates, limits, size);

        // 3. 실제 경로
        AtomicInteger calls = new AtomicInteger();
        Map<String, RouteResult[]> routes = estimated
                ? estimateRoutes(shortlist, origins, reaches)
                : fetchRoutes(shortlist, origins, routeClient, calls);

        List<Passed<RouteResult[]>> passed = new ArrayList<>();
        List<Candidate> complete = new ArrayList<>();
        boolean[] anyRoute = new boolean[n];
        for (Estimated e : shortlist) {
            RouteResult[] rs = routes.get(e.area().id());
            String failure = null;
            for (int i = 0; i < n; i++) {
                if (rs[i].ok()) {
                    anyRoute[i] = true;
                } else if (failure == null) {
                    failure = rs[i].status().name();
                }
            }
            if (failure != null) {
                warnings.add(new Warning(failure, e.area().name() + ": 일부 참여자의 경로를 확인하지 못해 제외했어요.",
                        e.area().id()));
                continue;
            }
            List<String> blocked = blockedBy(ps, rs);
            int max = maxMinutes(rs);
            complete.add(new Candidate(e.area(), rs, blocked, max));
            if (midpoint || blocked.isEmpty()) {
                passed.add(new Passed<>(e.area(), e.activity(), max, rs));
            }
        }
        for (int i = 0; i < n; i++) {
            if (!anyRoute[i] && !shortlist.isEmpty()) {
                warnings.add(new Warning("ROUTE_NOT_FOUND", ps.get(i).nickname()
                        + "님의 경로를 하나도 찾지 못했어요. 출발역을 확인해 주세요.", null));
                return result("FAILED", purpose, data, List.of(), null, null, warnings, estimated, calls.get(), 0);
            }
        }
        boolean partial = warnings.stream().anyMatch(w -> w.candidateAreaId() != null);

        // 4. 순위
        List<Passed<RouteResult[]>> ranked = midpoint ? passed : RecommendationRules.rank(passed);
        if (ranked.isEmpty()) {
            return result(partial ? "PARTIAL" : "DONE", purpose, data, List.of(), null,
                    midpoint ? new RecommendationResult.NoCandidate(List.of(), null,
                            "후보 역의 이동 경로를 확인하지 못했어요.") : noCandidate(ps, complete),
                    warnings, estimated, calls.get(), 0);
        }

        // 5. 방문 후보와 이점 문구
        AtomicInteger placeCalls = new AtomicInteger();
        Set<Visit> kinds = EnumSet.copyOf(purpose.visitMix());
        for (Subpurpose.Benefit b : purpose.benefits()) {
            switch (b) {
                case CAFE_AFTER, CAFE_STAY -> kinds.add(Visit.CAFE);
                case SECOND_ROUND -> kinds.add(Visit.BAR);
                case MENU_CHOICE -> kinds.add(Visit.RESTAURANT);
                default -> { }
            }
        }
        List<BenefitEvaluator.CardInput> inputs = new ArrayList<>();
        for (Passed<RouteResult[]> p : ranked) {
            Map<Visit, List<Place>> found = new EnumMap<>(Visit.class);
            for (Visit k : kinds) {
                placeCalls.incrementAndGet();
                found.put(k, places.search(k, p.area().lat(), p.area().lon(), PLACE_RADIUS_METERS));
            }
            int[] transfers = new int[n];
            for (int i = 0; i < n; i++) {
                transfers[i] = p.payload()[i].transfers();
            }
            inputs.add(new BenefitEvaluator.CardInput(p.area(), transfers, estimated, found));
        }
        List<BenefitEvaluator.Result> benefits = BenefitEvaluator.evaluate(inputs, purpose);

        List<Card> cards = new ArrayList<>();
        for (int c = 0; c < ranked.size(); c++) {
            Passed<RouteResult[]> p = ranked.get(c);
            List<RecommendationResult.VisitCandidate> visits = visits(benefits.get(c).evidence(),
                    inputs.get(c).places(), purpose);
            if (visits.isEmpty()) {
                warnings.add(new Warning("PLACE_NOT_FOUND", p.area().name() + ": 방문 후보 가게를 불러오지 못했어요.",
                        p.area().id()));
            }
            for (String missing : benefits.get(c).missing()) {
                log.debug("Benefit {} dropped for {}: no evidence place", missing, p.area().id());
            }
            cards.add(card(c + 1, p, ps, purpose, benefits.get(c).benefits(), visits, estimated));
        }
        log.info("Prototype recommendation: purpose={}, participants={}, shortlist={}, routeCalls={}, results={}",
                purpose, n, shortlist.size(), calls.get(), cards.size());
        return result(partial ? "PARTIAL" : "DONE", purpose, data, cards, BenefitEvaluator.commonSummary(benefits),
                null, warnings, estimated, calls.get(), placeCalls.get());
    }

    static StationArea midpointStation(StationData data, List<StationArea> origins) {
        double latitude = origins.stream().mapToDouble(StationArea::lat).average().orElseThrow();
        double longitude = origins.stream().mapToDouble(StationArea::lon).average().orElseThrow();
        return data.all().stream().filter(data::inRegion)
                .min(Comparator.comparingDouble((StationArea area) ->
                        StationArea.distanceMeters(latitude, longitude, area.lat(), area.lon()))
                        .thenComparing(StationArea::id))
                .orElseThrow(() -> new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "비교할 역 데이터가 없습니다."));
    }

    // ------------------------------------------------------------ 경로

    private TransitRouteClient routeClient() {
        if (props.estimateOnly()) {
            return null;
        }
        if (!kakaoRoutes.configured()) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                    "카카오 REST API 키가 없어 실제 경로를 조회할 수 없습니다. backend/.env 의 KAKAO_REST_API_KEY 를 확인하거나, "
                            + "화면 개발용으로 TRANSIT_PROVIDER=estimate 를 쓰세요.");
        }
        return kakaoRoutes;
    }

    /** 추정 모드: 그래프 시간 + 대기, 환승은 그래프 경로 기준. 도보는 알 수 없음. */
    private static Map<String, RouteResult[]> estimateRoutes(List<Estimated> shortlist, List<StationArea> origins,
                                                             List<Map<String, SubwayGraph.Reach>> reaches) {
        Map<String, RouteResult[]> out = new LinkedHashMap<>();
        for (Estimated e : shortlist) {
            RouteResult[] rs = new RouteResult[origins.size()];
            for (int i = 0; i < rs.length; i++) {
                SubwayGraph.Reach r = reaches.get(i).get(e.area().id());
                boolean sameStation = origins.get(i).id().equals(e.area().id());
                List<RouteLeg> legs = sameStation ? List.of() : List.of(new RouteLeg(Mode.SUBWAY, null, List.of()));
                rs[i] = new RouteResult(TransitRouteClient.Status.OK, (int) Math.round(e.estimates()[i]),
                        sameStation ? 0 : r.transfers(), null, null, legs);
            }
            out.put(e.area().id(), rs);
        }
        return out;
    }

    private Map<String, RouteResult[]> fetchRoutes(List<Estimated> shortlist, List<StationArea> origins,
                                                   TransitRouteClient client, AtomicInteger calls) {
        int n = origins.size();
        Map<String, RouteResult[]> out = new LinkedHashMap<>();
        Map<String, Future<RouteResult>[]> futures = new LinkedHashMap<>();
        Semaphore limit = new Semaphore(props.routeConcurrency());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Estimated e : shortlist) {
                @SuppressWarnings("unchecked")
                Future<RouteResult>[] fs = new Future[n];
                for (int i = 0; i < n; i++) {
                    StationArea from = origins.get(i);
                    StationArea to = e.area();
                    if (from.id().equals(to.id())) {
                        fs[i] = java.util.concurrent.CompletableFuture.completedFuture(RouteResult.ok(0, 0, 0));
                        continue;
                    }
                    if (calls.incrementAndGet() > props.routeBudget()) {
                        calls.decrementAndGet();
                        fs[i] = java.util.concurrent.CompletableFuture.completedFuture(
                                RouteResult.fail(TransitRouteClient.Status.QUOTA_EXCEEDED, "추천 1회 호출 예산 초과"));
                        continue;
                    }
                    fs[i] = pool.submit(() -> {
                        limit.acquire();
                        try {
                            return client.route(from.lat(), from.lon(), to.lat(), to.lon());
                        } finally {
                            limit.release();
                        }
                    });
                }
                futures.put(e.area().id(), fs);
            }
            for (Map.Entry<String, Future<RouteResult>[]> f : futures.entrySet()) {
                RouteResult[] rs = new RouteResult[n];
                for (int i = 0; i < n; i++) {
                    try {
                        rs[i] = f.getValue()[i].get();
                    } catch (ExecutionException ex) {
                        rs[i] = RouteResult.fail(TransitRouteClient.Status.API_ERROR, ex.getCause().getMessage());
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        rs[i] = RouteResult.fail(TransitRouteClient.Status.API_ERROR, "중단됨");
                    }
                }
                out.put(f.getKey(), rs);
            }
        }
        return out;
    }

    private static List<String> blockedBy(List<Participant> ps, RouteResult[] rs) {
        List<String> blocked = new ArrayList<>();
        for (int i = 0; i < ps.size(); i++) {
            if (!within(ps.get(i), rs[i])) {
                blocked.add(ps.get(i).nickname());
            }
        }
        return blocked;
    }

    /** 실측 값에는 여유를 주지 않는다 (명세서 10.5). 출발·도착이 역이라 처음·마지막 도보 추정 성분이 없다. */
    static boolean within(Participant p, RouteResult r) {
        if (r.minutes() > p.travelLimit()) {
            return false;
        }
        if (p.maxTransfers() != null && r.transfers() > p.maxTransfers()) {
            return false;
        }
        return p.maxWalkingMinutes() == null || r.walkingMinutes() == null || r.walkingMinutes() <= p.maxWalkingMinutes();
    }

    private static int maxMinutes(RouteResult[] rs) {
        int m = 0;
        for (RouteResult r : rs) {
            m = Math.max(m, r.minutes());
        }
        return m;
    }

    private record Candidate(StationArea area, RouteResult[] routes, List<String> blocked, int maxMinutes) {
    }

    /** 통과 후보가 없을 때: 가장 덜 넘는 후보 기준으로 누구의 제한 때문인지와 그곳의 시간 (명세서 3.5). */
    private static RecommendationResult.NoCandidate noCandidate(List<Participant> ps, List<Candidate> complete) {
        if (complete.isEmpty()) {
            return new RecommendationResult.NoCandidate(List.of(), null,
                    "조건에 맞는 후보의 경로를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
        Candidate nearest = complete.stream().min(java.util.Comparator.comparingInt((Candidate c) -> {
            int worst = 0;
            for (int i = 0; i < ps.size(); i++) {
                worst = Math.max(worst, c.routes()[i].minutes() - ps.get(i).travelLimit());
            }
            return worst;
        }).thenComparingInt(Candidate::maxMinutes)).orElseThrow();
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < ps.size(); i++) {
            Participant p = ps.get(i);
            if (nearest.blocked().contains(p.nickname())) {
                parts.add(p.nickname() + "님의 이동 제한(" + p.travelLimit() + "분)");
            }
        }
        StringBuilder sb = new StringBuilder(String.join(", ", parts)).append(" 안에 드는 곳이 없어요. ");
        sb.append("가장 가까운 곳은 ").append(nearest.area().name()).append("이고 ");
        List<String> times = new ArrayList<>();
        for (int i = 0; i < ps.size(); i++) {
            if (nearest.blocked().contains(ps.get(i).nickname())) {
                times.add(ps.get(i).nickname() + "님 " + nearest.routes()[i].minutes() + "분");
            }
        }
        sb.append(String.join(", ", times)).append(" 걸려요.");
        return new RecommendationResult.NoCandidate(nearest.blocked(), nearest.maxMinutes(), sb.toString());
    }

    // ------------------------------------------------------------ 카드

    private static Card card(int rank, Passed<RouteResult[]> p, List<Participant> ps, Subpurpose purpose,
                             List<RecommendationResult.Benefit> benefits,
                             List<RecommendationResult.VisitCandidate> visits, boolean estimated) {
        List<ParticipantTravel> travels = new ArrayList<>();
        int min = Integer.MAX_VALUE;
        int max = 0;
        for (int i = 0; i < ps.size(); i++) {
            RouteResult r = p.payload()[i];
            travels.add(new ParticipantTravel(ps.get(i).nickname(), r.minutes(), r.transfers(), r.walkingMinutes(),
                    ps.get(i).travelLimit(), within(ps.get(i), r), r.legs()));
            min = Math.min(min, r.minutes());
            max = Math.max(max, r.minutes());
        }
        int spread = max - min;
        String note = spread > RecommendationRules.SPREAD_NOTE_MINUTES
                ? "이동시간 차이가 커요 (가장 긴 사람 " + max + "분, 가장 짧은 사람 " + min + "분)" : null;
        List<String> blocked = blockedBy(ps, p.payload());
        StationArea a = p.area();
        return new Card(a.id(), a.name(), a.lines(),
                new RecommendationResult.ArrivalPoint(a.lat(), a.lon(), "STATION", false), rank, benefits,
                new RecommendationResult.Travel(max, spread, note, blocked.isEmpty(), blocked, estimated),
                visits, p.rank(), new RecommendationResult.Scores(p.rank()),
                RecommendationRules.metrics(a, purpose), travels);
    }

    /** 근거 장소를 먼저, 이어서 목적의 분류 구성대로 최대 5곳 (명세서 10.11: 근거 장소는 이 목록에 포함). */
    static List<RecommendationResult.VisitCandidate> visits(List<Place> evidence, Map<Visit, List<Place>> found,
                                                            Subpurpose purpose) {
        LinkedHashMap<String, Place> chosen = new LinkedHashMap<>();
        evidence.forEach(p -> chosen.putIfAbsent(p.id(), p));
        Map<Visit, Integer> cursor = new EnumMap<>(Visit.class);
        for (Visit k : purpose.visitMix()) {
            if (chosen.size() >= Math.max(MAX_VISITS, evidence.size())) {
                break;
            }
            List<Place> pool = found.getOrDefault(k, List.of());
            int i = cursor.getOrDefault(k, 0);
            while (i < pool.size() && chosen.containsKey(pool.get(i).id())) {
                i++;
            }
            if (i < pool.size()) {
                chosen.put(pool.get(i).id(), pool.get(i));
                i++;
            }
            cursor.put(k, i);
        }
        return chosen.values().stream().map(p -> new RecommendationResult.VisitCandidate(p.id(), p.name(),
                p.category(), p.address(), walkMinutes(p.distanceMeters()), true, p.placeUrl(), UNVERIFIED)).toList();
    }

    static int walkMinutes(double meters) {
        return (int) Math.max(1, Math.round(meters * 1.3 / 75));
    }

    private RecommendationResult result(String status, Subpurpose purpose, StationData data, List<Card> cards,
                                               String summary, RecommendationResult.NoCandidate none,
                                               List<Warning> warnings, boolean estimated, int routeCalls,
                                               int placeCalls) {
        return new RecommendationResult(status, purpose.name(),
                new RecommendationResult.Versions(Subpurpose.POLICY_VERSION, Subpurpose.SCORING_VERSION,
                        data.graph().version(), data.analysisVersion(), data.dataAsOf()),
                cards, summary, none, warnings,
                new RecommendationResult.Usage(estimated ? "estimate" : "kakao", routeCalls, props.routeBudget(), placeCalls));
    }
}
