package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.kakao.KakaoQuota;
import com.example.meetpoint.location.PlaceSearchClient;
import com.example.meetpoint.location.PlaceSearchClient.Place;
import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.CustomPurposeDictionary.Theme;
import com.example.meetpoint.purpose.PurposeInterpreter;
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
import com.example.meetpoint.transit.preference.RoutePreference;
import com.example.meetpoint.transit.preference.TransitPreference;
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
 * 출발지는 실제 출발 장소 좌표다 (D-25). 좌표는 이 메서드 안에서만 쓰고 저장·로그·응답에 넣지 않는다 (15.2).
 * 로그에는 참여자 이름·출발지를 남기지 않는다.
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

    private final KakaoQuota quota;   // null 이면 일일 한도를 보지 않음 (단위 테스트)
    private final CustomPurposeDictionary dictionary;

    @org.springframework.beans.factory.annotation.Autowired
    public PrototypeRecommendationService(StationDataRepository repository, KakaoTransitRouteClient kakaoRoutes,
                                          PlaceSearchClient places, RecommendationProperties props, KakaoQuota quota,
                                          CustomPurposeDictionary dictionary) {
        this.repository = repository;
        this.kakaoRoutes = kakaoRoutes;
        this.places = places;
        this.props = props;
        this.quota = quota;
        this.dictionary = dictionary;
    }

    public PrototypeRecommendationService(StationDataRepository repository, KakaoTransitRouteClient kakaoRoutes,
                                          PlaceSearchClient places, RecommendationProperties props, KakaoQuota quota) {
        this(repository, kakaoRoutes, places, props, quota, new CustomPurposeDictionary());
    }

    PrototypeRecommendationService(StationDataRepository repository, KakaoTransitRouteClient kakaoRoutes,
                                   PlaceSearchClient places, RecommendationProperties props) {
        this(repository, kakaoRoutes, places, props, null);
    }

    /**
     * 세 보기의 역별 검색을 공유하고 검색어와 대표 업종을 먼저 확보한다.
     */
    static final int PLACE_CALLS_PER_JOB = 24;
    /** 직접 입력 검색어로 찾은 가게를 카드 방문 후보 앞에 최대 몇 곳 둘지 (D-40) */
    static final int MAX_KEYWORD_VISITS = 3;

    /** 요청의 목적과 직접 입력 해석 → 이번 추천의 목적 적합도 기준 (D-40). 모르는 테마 코드는 버린다. */
    PurposeFit fit(PrototypeRecommendationRequest request) {
        PrototypeRecommendationRequest.CustomPurpose c = request.customPurpose();
        if (c == null) {
            return PurposeFit.of(request.subpurposeCode());
        }
        Theme theme = dictionary.theme(c.themeCode()).orElse(null);
        String keyword = c.keyword() == null || c.keyword().isBlank() ? null : c.keyword().trim();
        return new PurposeFit(request.subpurposeCode(), theme, keyword);
    }

    private static RecommendationResult.CustomPurposeView customView(PrototypeRecommendationRequest request,
                                                                     PurposeFit fit) {
        PrototypeRecommendationRequest.CustomPurpose c = request.customPurpose();
        if (c == null) {
            return null;
        }
        PurposeInterpreter.Source source;
        try {
            source = c.source() == null ? PurposeInterpreter.Source.FALLBACK : PurposeInterpreter.Source.valueOf(c.source());
        } catch (IllegalArgumentException e) {
            source = PurposeInterpreter.Source.FALLBACK;
        }
        String message = new PurposeInterpreter.Interpretation(fit.base(), fit.theme(), fit.keyword(), source).message();
        return new RecommendationResult.CustomPurposeView(fit.theme() == null ? null : fit.theme().code(),
                fit.theme() == null ? null : fit.theme().label(), fit.keyword(), source.name(),
                fit.theme() != null && fit.theme().storeBasis(), message);
    }

    /** 출발·후보로 고를 수 있는 역 (테스트 범위). */
    public List<StationArea> stations() {
        StationData data = repository.get();
        return data.all().stream().filter(data::inRegion).filter(StationArea::hasMetrics)
                .sorted(java.util.Comparator.comparing(StationArea::name)).toList();
    }

    public RecommendationResult recommend(PrototypeRecommendationRequest request) {
        StationData data = repository.get();
        return recommend(request, data, routeClientFor(request.participants().size()));
    }

    public RecommendationResult recommendMidpoint(PrototypeRecommendationRequest request) {
        return recommend(request, repository.get(), routeClientFor(request.participants().size()), true);
    }

    /** 비동기 작업용: 진행 상황을 알리며 계산한다 (명세서 14장). */
    public RecommendationResult recommend(PrototypeRecommendationRequest request, boolean midpoint,
                                          RecommendationProgress progress) {
        return recommend(request, repository.get(), routeClientFor(request.participants().size()), midpoint, progress);
    }

    /**
     * 작업을 만들기 전에 바로 알 수 있는 오류를 낸다: 데이터 미적재, 카카오 키 없음, 출발지가 범위 밖.
     * 이 검사를 통과하면 작업 안에서 생기는 오류는 경로·장소 조회 실패뿐이다.
     */
    public List<String> preflight(PrototypeRecommendationRequest request) {
        StationData data = repository.get();
        TransitRouteClient client = routeClient();
        List<String> near = request.participants().stream().map(p -> Origins.resolve(p, data).near()).toList();
        if (client != null) {
            checkPlaceQuota();
        }
        return near;
    }

    /** 장소 검색 한도가 모자라면 시작하지 않는다 (명세서 16.3): 카드 3장 × 분류 3가지. 대신할 자료가 없다. */
    void checkPlaceQuota() {
        if (quota != null && quota.usage(KakaoQuota.Api.LOCAL).remaining() < PLACE_CALLS_PER_JOB) {
            throw new BusinessException(ErrorCode.QUOTA_EXCEEDED,
                    "오늘 쓸 수 있는 장소 검색 한도에 닿아 추천을 시작할 수 없어요. 내일 다시 시도해 주세요.");
        }
    }

    /**
     * 이번 작업이 쓸 최대 경로 호출 수(참여자 수 × 축소 후보 수, ≤ 작업 예산)만큼 오늘 한도가 남았는지 (명세서 16.3).
     * 모자라면 호출하지 않고 노선망 추정으로 추천한다 (D-109).
     */
    boolean routeQuotaLeft(int participants) {
        if (quota == null) {
            return true;
        }
        int[] sizes = RecommendationRules.shortlistSizes(participants, props.routeBudget());
        int routes = Math.min(props.jobCallBudget(), participants * (sizes[0] + sizes[1]));
        return quota.usage(KakaoQuota.Api.ROUTE).remaining() >= routes;
    }

    /** 이번 작업에 쓸 경로 제공자. null 이면 노선망 추정 (추정 모드이거나 오늘 경로 한도가 모자람). */
    private TransitRouteClient routeClientFor(int participants) {
        TransitRouteClient client = routeClient();
        return client == null || routeQuotaLeft(participants) ? client : null;
    }

    /** @param routeClient null 이면 추정 모드 (우리 노선망 시간, 외부 호출 없음) */
    RecommendationResult recommend(PrototypeRecommendationRequest request, StationData data,
                                   TransitRouteClient routeClient) {
        return recommend(request, data, routeClient, false);
    }

    RecommendationResult recommend(PrototypeRecommendationRequest request, StationData data,
                                   TransitRouteClient routeClient, boolean midpoint) {
        return recommend(request, data, routeClient, midpoint, RecommendationProgress.NONE);
    }

    RecommendationResult recommend(PrototypeRecommendationRequest request, StationData data,
                                   TransitRouteClient routeClient, boolean midpoint, RecommendationProgress progress) {
        progress.stage(RecommendationProgress.Stage.ESTIMATING);
        PurposeFit fit = fit(request);
        Subpurpose purpose = fit.base();
        boolean walk = !midpoint && fit.theme() != null && "walk".equals(fit.theme().code());
        RecommendationResult.CustomPurposeView custom = customView(request, fit);
        List<Participant> ps = request.participants();
        int n = ps.size();
        int[] limits = ps.stream().mapToInt(Participant::travelLimit).toArray();
        List<Origins.Origin> origins = ps.stream().map(p -> Origins.resolve(p, data)).toList();
        List<Warning> warnings = new ArrayList<>();

        // 1~2. 추정과 축소
        Map<String, Map<String, SubwayGraph.Reach>> reachCache = new java.util.HashMap<>();
        List<Estimated> estimates = new ArrayList<>();
        RecommendationResult.Midpoint midpointInfo = null;
        List<StationArea> candidates;
        if (midpoint) {
            // 비교 버전(중간 역)은 기존 서비스처럼 역에 도착한다 (상권 중심 옮기기 D-36 을 쓰지 않음)
            StationArea s = midpointStation(data, origins);
            StationArea m = new StationArea(s.id(), s.name(), s.lines(), s.lat(), s.lon(), s.address(), s.metrics());
            midpointInfo = new RecommendationResult.Midpoint(m.id(), m.name(), midpointDistance(m, origins));
            candidates = List.of(m);
        } else {
            candidates = List.copyOf(data.all());
        }
        Set<String> excludedIds = Set.copyOf(request.excluded());
        for (StationArea station : candidates) {
            WalkCourses.Entry course = walk ? WalkCourses.entry(station.id()) : null;
            if (!midpoint && (!data.inRegion(station) || excludedIds.contains(station.id())
                    || (walk ? course == null : !station.hasMetrics() || !fit.meets(station)))) {
                continue;
            }
            StationArea a = course == null ? station : course.destination(station);
            double[] est = new double[n];
            boolean reachable = true;
            for (int i = 0; i < n; i++) {
                double best = Double.POSITIVE_INFINITY;
                for (Origins.Access ac : origins.get(i).access()) {
                    double t;
                    // 역에 내려 상권 중심까지 걷는 시간 (D-36, 옮기지 않았으면 0)
                    if (ac.station().id().equals(a.id())) {
                        t = Math.min(ac.minutes() + a.arrivalWalkMinutes(), origins.get(i).walkTo(a));
                    } else {
                        SubwayGraph.Reach r = reachCache.computeIfAbsent(ac.station().id(),
                                id -> data.graph().reachFrom(id)).get(a.id());
                        if (r == null) {
                            continue;
                        }
                        t = ac.minutes() + RecommendationRules.WAIT_MINUTES + r.minutes() + a.arrivalWalkMinutes();
                    }
                    if (t < best) {
                        best = t;
                    }
                }
                if (Double.isInfinite(best) && (!midpoint || routeClient == null)) {
                    reachable = false;
                    break;
                }
                est[i] = Double.isInfinite(best) ? Double.NaN : best;
            }
            if (reachable) {
                estimates.add(new Estimated(a, est, course == null ? fit.activity(a) : WalkCourses.score(course.course())));
            }
        }
        List<Estimated> shortlist;
        if (midpoint) {
            shortlist = estimates;
        } else {
            // 목적 위주 축소 + 가까운 순 후보 추가 (D-38, 호출 예산 안)
            int[] sizes = RecommendationRules.shortlistSizes(n, props.routeBudget());
            if (walk) {
                shortlist = estimates.stream().sorted(Comparator.comparingDouble(Estimated::maxEstimate)
                        .thenComparing(e -> e.area().id())).limit(sizes[0] + sizes[1]).toList();
            } else {
                List<Estimated> byPurpose = RecommendationRules.shortlist(estimates, limits, sizes[0]);
                shortlist = new ArrayList<>(byPurpose);
                shortlist.addAll(RecommendationRules.shortlistNearby(estimates, limits, sizes[1], byPurpose));
            }
        }

        // 3. 실제 경로
        AtomicInteger calls = new AtomicInteger();
        progress.stage(RecommendationProgress.Stage.ROUTING);
        Map<String, Trip[]> fetched = routeClient == null ? null
                : fetchRoutes(shortlist, origins, ps, routeClient, calls, progress);
        // 도중에 한도가 차면 받은 경로도 버리고 모두 추정으로 바꾼다: 실제와 추정을 섞으면 후보끼리 비교가 어긋난다 (D-109)
        boolean estimated = fetched == null || quotaExceeded(fetched);
        Map<String, Trip[]> routes = estimated ? estimateRoutes(data, shortlist, origins, ps) : fetched;
        if (estimated) {
            shortlist = withEstimates(shortlist, routes);
            addEstimateWarnings(warnings, ps, routes, !data.bus().isEmpty());
        }

        // 선호를 적용하지 못한 참여자 안내 (구간 시간 없음 → 최적으로 대체, 4.4-4)
        for (int i = 0; i < n; i++) {
            int idx = i;
            TransitPreference pref = ps.get(i).preferenceOrDefault();
            if (pref != TransitPreference.OPTIMAL && routes.values().stream().anyMatch(t -> t[idx].preferenceFallback())) {
                warnings.add(new Warning("PREFERENCE_UNAVAILABLE", ps.get(i).nickname() + "님의 '" + pref.label()
                        + "' 선호는 일부 후보에서 구간 정보가 없어 최단 경로로 계산했어요.", null));
            }
        }

        List<Passed<Trip[]>> passed = new ArrayList<>();
        List<Passed<Trip[]>> nearbyPassed = new ArrayList<>();
        List<Candidate> complete = new ArrayList<>();
        Map<String, String> excluded = new java.util.HashMap<>();
        Map<String, Double> finalScores = new java.util.HashMap<>();
        boolean[] anyRoute = new boolean[n];
        for (Estimated e : shortlist) {
            Trip[] rs = routes.get(e.area().id());
            String failure = null;
            for (int i = 0; i < n; i++) {
                if (rs[i].route().ok()) {
                    anyRoute[i] = true;
                } else if (failure == null) {
                    failure = rs[i].route().status().name();
                }
            }
            if (failure != null) {
                warnings.add(new Warning(failure, e.area().name() + ": 일부 참여자의 경로를 확인하지 못해 제외했어요.",
                        e.area().id()));
                excluded.put(e.area().id(), failure);
                continue;
            }
            List<String> blocked = blockedBy(ps, rs);
            int max = maxMinutes(rs);
            complete.add(new Candidate(e.area(), rs, blocked, max));
            if (midpoint || blocked.isEmpty()) {
                finalScores.put(e.area().id(), e.activity());
                passed.add(new Passed<>(e.area(), e.activity(), max, rs));
                if (!midpoint && !walk) {
                    double nearbyScore = RecommendationRules.fairRank(e.activity(), max - minMinutes(rs));
                    nearbyPassed.add(new Passed<>(e.area(), nearbyScore, max, rs));
                }
            } else {
                excluded.put(e.area().id(), "BLOCKED_BY_LIMIT");
            }
        }
        for (int i = 0; i < n; i++) {
            if (!anyRoute[i] && !shortlist.isEmpty()) {
                // 실패 원인이 장애면 출발지 탓으로 안내하지 않는다 (한도 초과는 위에서 추정으로 바뀜)
                int idx = i;
                boolean outage = shortlist.stream().allMatch(e ->
                        routes.get(e.area().id())[idx].route().status().retryable());
                if (outage) {
                    warnings.add(new Warning("API_UNAVAILABLE",
                            "경로 조회 서비스가 응답하지 않아 추천을 마치지 못했어요. 잠시 후 다시 시도해 주세요.", null));
                } else {
                    warnings.add(new Warning("ROUTE_NOT_FOUND", ps.get(i).nickname()
                            + "님의 경로를 하나도 찾지 못했어요. 출발지를 확인해 주세요.", null));
                }
                progress.candidates(outcomes(shortlist, excluded, finalScores, List.of(), List.of(), List.of(), List.of()));
                return withCustom(result("FAILED", purpose, data, List.of(), null, null, warnings, estimated,
                        calls.get(), 0, midpointInfo), custom);
            }
        }
        boolean partial = warnings.stream().anyMatch(w -> w.candidateAreaId() != null);

        // 4. 기존 두 보기 순위. 균형 추천은 산책·중간역 분기 이후 계산한다.
        List<Passed<Trip[]>> ranked = midpoint ? passed : walk ? WalkCourses.rank(passed) : RecommendationRules.rank(passed);
        List<Passed<Trip[]>> nearbyRanked = midpoint || walk ? List.of() : RecommendationRules.rankNearby(nearbyPassed);
        if (ranked.isEmpty()) {
            progress.candidates(outcomes(shortlist, excluded, finalScores, List.of(), List.of(), List.of(), List.of()));
            // 명세서 14장: 완전한 후보(모든 참여자 경로 확인)가 0개면 FAILED. 제한 때문에 없는 것은 DONE + 안내
            boolean noComplete = complete.isEmpty() && !shortlist.isEmpty();
            String status = noComplete ? "FAILED" : partial ? "PARTIAL" : "DONE";
            RecommendationResult.NoCandidate none = noComplete
                    ? new RecommendationResult.NoCandidate(List.of(), null, routeFailureMessage(excluded))
                    : midpoint ? new RecommendationResult.NoCandidate(List.of(), null, "후보 역의 이동 경로를 확인하지 못했어요.")
                    : noCandidate(ps, complete);
            return withCustom(result(status, purpose, data, List.of(), null, none, warnings, estimated, calls.get(), 0,
                    midpointInfo), custom);
        }

        if (walk) {
            progress.stage(RecommendationProgress.Stage.PLACES);
            List<Card> cards = new ArrayList<>();
            List<BenefitEvaluator.Result> evidence = new ArrayList<>();
            for (Passed<Trip[]> p : ranked) {
                var course = WalkCourses.entry(p.area().id()).course();
                var reason = new RecommendationResult.Benefit(WalkCourses.EVIDENCE_CODE, course.name(),
                        course.meetingPoint(), null, List.of());
                evidence.add(new BenefitEvaluator.Result(List.of(reason), List.of(), List.of()));
                cards.add(card(cards.size() + 1, p, ps, origins, fit, List.of(), List.of(), estimated, course));
            }
            progress.candidates(outcomes(shortlist, excluded, finalScores, ranked, evidence, List.of(), List.of()));
            return withCustom(result(partial ? "PARTIAL" : "DONE", purpose, data, cards,
                    "모두의 이동 제한을 지킨 코스 중, 최장 이동시간이 가장 짧은 곳과 15분 이내인 곳을 산책 코스 점수로 정렬했어요.",
                    null, warnings, estimated, calls.get(), 0, null, null), custom);
        }

        // 5. 방문 후보와 이점 문구
        progress.stage(RecommendationProgress.Stage.PLACES);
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
        List<Passed<Trip[]>> balanced = midpoint ? List.of() : BalancedRanking.select(passed,
                trips -> java.util.Arrays.stream(trips).mapToInt(t -> t.route().minutes()).toArray(),
                java.util.Arrays.stream(limits).max().orElseThrow(), data);
        // 각 역에 대표 업종과 키워드 조회를 보장하고 남는 예산을 균형 보기부터 배분한다.
        var ids = new java.util.LinkedHashSet<String>();
        for (var group : List.of(balanced, ranked, nearbyRanked)) {
            group.forEach(p -> ids.add(p.area().id()));
        }
        int available = PLACE_CALLS_PER_JOB - (fit.keyword() == null ? 0 : ids.size());
        Map<String, Integer> allowance = new java.util.HashMap<>();
        int index = 0;
        for (String id : ids) {
            allowance.put(id, available / ids.size() + (index++ < available % ids.size() ? 1 : 0));
        }
        var orderedKinds = new java.util.LinkedHashSet<>(purpose.visitMix());
        orderedKinds.addAll(kinds);
        Map<String, Map<Visit, List<Place>>> foundByArea = new java.util.HashMap<>();
        java.util.function.Function<StationArea, Map<Visit, List<Place>>> placesOf = area ->
                foundByArea.computeIfAbsent(area.id(), id -> {
                    Map<Visit, List<Place>> found = new EnumMap<>(Visit.class);
                    for (Visit k : orderedKinds) {
                        if (found.size() >= allowance.get(id)) break;
                        placeCalls.incrementAndGet();
                        found.put(k, places.search(k, area.destLat(), area.destLon(), PLACE_RADIUS_METERS));
                    }
                    return found;
                });
        // 직접 입력 검색어 (D-40): 후보마다 한 번
        Map<String, List<Place>> keywordByArea = new java.util.HashMap<>();
        java.util.function.Function<StationArea, List<Place>> keywordOf = area -> fit.keyword() == null ? List.of()
                : keywordByArea.computeIfAbsent(area.id(), id -> {
                    placeCalls.incrementAndGet();
                    int radius = fit.theme() != null && fit.theme().searchRadius() != null
                            ? fit.theme().searchRadius() : PLACE_RADIUS_METERS;
                    return places.searchKeyword(fit.keyword(), area.destLat(), area.destLon(), radius);
                });
        PurposeFitExplainer.Ranks fitRanks = PurposeFitExplainer.Ranks.of(
                data.all().stream().filter(data::inRegion).toList(), fit);
        View main = view(ranked, placesOf, keywordOf, ps, origins, fit, estimated, warnings, fitRanks);
        View nearby = midpoint ? null
                : view(nearbyRanked, placesOf, keywordOf, ps, origins, fit, estimated, warnings, fitRanks);

        View combined = balanced.isEmpty() ? null
                : view(balanced, placesOf, keywordOf, ps, origins, fit, estimated, warnings, fitRanks);
        progress.candidates(outcomes(shortlist, excluded, finalScores, ranked, main.benefits(), nearbyRanked, balanced));
        log.info("Prototype recommendation: purpose={}, theme={}, participants={}, shortlist={}, routeCalls={}, results={}+{}",
                purpose, fit.theme() == null ? "-" : fit.theme().code(), n, shortlist.size(), calls.get(),
                main.cards().size(), nearby == null ? 0 : nearby.cards().size());
        return withCustom(result(partial ? "PARTIAL" : "DONE", purpose, data, main.cards(),
                BenefitEvaluator.commonSummary(main.benefits()), null, warnings, estimated, calls.get(),
                placeCalls.get(), midpointInfo, nearby == null ? null : nearby.cards()), custom)
                .withBalanced(combined == null ? null : withDistricts(combined.cards(), data));
    }

    private static RecommendationResult withCustom(RecommendationResult r, RecommendationResult.CustomPurposeView c) {
        if (c == null) {
            return r;
        }
        return new RecommendationResult(r.status(), r.subpurposeCode(), r.versions(), r.recommendations(),
                r.commonSummary(), r.noCandidateWithinLimits(), r.warnings(), r.usage(), r.midpoint(),
                r.nearbyRecommendations(), c);
    }

    /** 한 보기의 카드와 이점 판정. 이점 비교("다른 후보보다 짧음")는 같은 보기 안에서만 한다. */
    private record View(List<Card> cards, List<BenefitEvaluator.Result> benefits) {
    }

    private View view(List<Passed<Trip[]>> ranked, java.util.function.Function<StationArea, Map<Visit, List<Place>>> placesOf,
                      java.util.function.Function<StationArea, List<Place>> keywordOf,
                      List<Participant> ps, List<Origins.Origin> origins, PurposeFit fit, boolean estimated,
                      List<Warning> warnings, PurposeFitExplainer.Ranks fitRanks) {
        Subpurpose purpose = fit.base();
        int n = ps.size();
        List<BenefitEvaluator.CardInput> inputs = new ArrayList<>();
        for (Passed<Trip[]> p : ranked) {
            int[] transfers = new int[n];
            for (int i = 0; i < n; i++) {
                transfers[i] = p.payload()[i].route().transfers();
            }
            inputs.add(new BenefitEvaluator.CardInput(p.area(), transfers, estimated, placesOf.apply(p.area())));
        }
        List<BenefitEvaluator.Result> benefits = BenefitEvaluator.evaluate(inputs, purpose);
        List<Card> cards = new ArrayList<>();
        for (int c = 0; c < ranked.size(); c++) {
            Passed<Trip[]> p = ranked.get(c);
            List<Place> keywordPlaces = keywordOf.apply(p.area());
            List<RecommendationResult.VisitCandidate> visits = visits(keywordPlaces,
                    benefits.get(c).evidence(), inputs.get(c).places(), purpose);
            if (fit.keyword() != null && keywordPlaces.isEmpty()
                    && warnings.stream().noneMatch(w -> "KEYWORD_PLACE_NOT_FOUND".equals(w.code())
                    && p.area().id().equals(w.candidateAreaId()))) {
                warnings.add(new Warning("KEYWORD_PLACE_NOT_FOUND", p.area().name() + ": '" + fit.keyword()
                        + "' 가게를 근처에서 찾지 못해 목적에 맞는 다른 가게를 보여 드려요.", p.area().id()));
            }
            if (visits.isEmpty() && warnings.stream().noneMatch(w -> "PLACE_NOT_FOUND".equals(w.code())
                    && p.area().id().equals(w.candidateAreaId()))) {
                warnings.add(new Warning("PLACE_NOT_FOUND", p.area().name() + ": 방문 후보 가게를 불러오지 못했어요.",
                        p.area().id()));
            }
            for (String missing : benefits.get(c).missing()) {
                log.debug("Benefit {} dropped for {}: no evidence place", missing, p.area().id());
            }
            cards.add(card(c + 1, p, ps, origins, fit, benefits.get(c).benefits(), visits, estimated, null)
                    .withPurposeFit(PurposeFitExplainer.explain(p.area(), fit, fit.activity(p.area()), keywordPlaces.size(),
                            fitRanks)));
        }
        return new View(cards, benefits);
    }

    /** 비교 버전 A: 실제 출발 좌표들의 평균(지리적 중심)에서 직선거리가 가장 가까운 테스트 범위 역 (명세서 22.7). */
    static StationArea midpointStation(StationData data, List<Origins.Origin> origins) {
        double latitude = origins.stream().mapToDouble(Origins.Origin::lat).average().orElseThrow();
        double longitude = origins.stream().mapToDouble(Origins.Origin::lng).average().orElseThrow();
        return data.all().stream().filter(data::inRegion)
                .min(Comparator.comparingDouble((StationArea area) ->
                        StationArea.distanceMeters(latitude, longitude, area.lat(), area.lon()))
                        .thenComparing(StationArea::id))
                .orElseThrow(() -> new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "비교할 역 데이터가 없습니다."));
    }

    /** 모든 후보가 경로 조회 실패로 빠졌을 때, 원인에 맞는 안내. */
    private static String routeFailureMessage(Map<String, String> excluded) {
        boolean outage = !excluded.isEmpty() && excluded.values().stream().allMatch(code ->
                code.equals(TransitRouteClient.Status.API_UNAVAILABLE.name())
                        || code.equals(TransitRouteClient.Status.API_TIMEOUT.name()));
        if (outage) {
            return "경로 조회 서비스가 응답하지 않아 추천을 마치지 못했어요. 잠시 후 다시 시도해 주세요.";
        }
        return "후보 역의 경로를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.";
    }

    /** 기록용 후보 결과 (우리가 계산한 값만). */
    private static List<RecommendationProgress.CandidateOutcome> outcomes(List<Estimated> shortlist,
                                                                          Map<String, String> excluded,
                                                                          Map<String, Double> finalScores,
                                                                          List<Passed<Trip[]>> ranked,
                                                                          List<BenefitEvaluator.Result> benefits,
                                                                          List<Passed<Trip[]>> nearbyRanked,
                                                                          List<Passed<Trip[]>> balanced) {
        Map<String, Integer> balancedOf = new java.util.HashMap<>();
        for (int c = 0; c < balanced.size(); c++) {
            balancedOf.put(balanced.get(c).area().id(), c + 1);
        }
        Map<String, Integer> nearbyOf = new java.util.HashMap<>();
        for (int c = 0; c < nearbyRanked.size(); c++) {
            nearbyOf.put(nearbyRanked.get(c).area().id(), c + 1);
        }
        Map<String, Integer> rankOf = new java.util.HashMap<>();
        Map<String, List<String>> codesOf = new java.util.HashMap<>();
        for (int c = 0; c < ranked.size(); c++) {
            String id = ranked.get(c).area().id();
            rankOf.put(id, c + 1);
            codesOf.put(id, c < benefits.size() ? benefits.get(c).benefits().stream()
                    .map(RecommendationResult.Benefit::code)
                    .filter(code -> !code.equals(Subpurpose.Benefit.ONE_RIDE_FOR_ALL.name()))
                    .toList() : List.of());
        }
        return shortlist.stream().map(e -> {
            String id = e.area().id();
            Integer rank = rankOf.get(id);
            String reason = rank != null ? null : excluded.getOrDefault(id, "NOT_SELECTED");
            return new RecommendationProgress.CandidateOutcome(id, e.estimates().clone(), e.activity(), rank, reason,
                    codesOf.getOrDefault(id, List.of()), nearbyOf.get(id), finalScores.get(id), balancedOf.get(id));
        }).toList();
    }

    private static int midpointDistance(StationArea station, List<Origins.Origin> origins) {
        double latitude = origins.stream().mapToDouble(Origins.Origin::lat).average().orElseThrow();
        double longitude = origins.stream().mapToDouble(Origins.Origin::lng).average().orElseThrow();
        return (int) Math.round(StationArea.distanceMeters(latitude, longitude, station.lat(), station.lon()));
    }

    // ------------------------------------------------------------ 경로

    /**
     * 참여자 한 명의 경로와 도보 판단.
     *
     * @param walkOnly 출발지에서 후보 역까지 걸어가는 경우 (경로 API 를 부르지 않았거나 경로 없음)
     */
    record Trip(RouteResult route, Origins.Walk walk, boolean walkOnly, Double preferenceScore,
                boolean preferenceFallback) {

        Trip(RouteResult route, Origins.Walk walk, boolean walkOnly) {
            this(route, walk, walkOnly, null, false);
        }
    }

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

    private static boolean quotaExceeded(Map<String, Trip[]> routes) {
        return routes.values().stream().flatMap(java.util.Arrays::stream)
                .anyMatch(t -> t.route().status() == TransitRouteClient.Status.QUOTA_EXCEEDED);
    }

    private void addEstimateWarnings(List<Warning> warnings, List<Participant> ps, Map<String, Trip[]> routes,
                                     boolean withBus) {
        for (int i = 0; i < ps.size(); i++) {
            int idx = i;
            // 노선을 모르는 버스 구간 = 역까지 거리로 어림한 것
            if (routes.values().stream().flatMap(t -> t[idx].route().legs().stream())
                    .anyMatch(l -> l.mode() == Mode.BUS && l.lineNames().isEmpty())) {
                warnings.add(new Warning("ORIGIN_BUS_ESTIMATE", ps.get(i).nickname()
                        + "님 출발지는 걸어서 15분 안에 역이 없어, 가까운 역까지 버스로 가는 것으로 추정했어요.", null));
            }
        }
        warnings.add(new Warning("TRAVEL_ESTIMATED", props.estimateOnly()
                ? "이동시간은 노선 데이터 추정값입니다 (TRANSIT_PROVIDER=estimate). 실제와 다를 수 있어요."
                : "오늘 쓸 수 있는 실제 경로 조회를 다 써서 " + (withBus ? "지하철과 버스 노선으로 계산한" : "지하철 기준")
                        + " 예상 시간으로 추천했어요. " + (withBus ? "교통 상황" : "버스 노선")
                        + ", 교통수단 선호, 최대 도보 시간은 반영하지 못해 실제와 다를 수 있어요.", null));
    }

    /**
     * 한도 없이 쓰는 예상 경로 (D-109, D-110): 버스와 지하철 노선망에서 가장 빠른 경로, 버스 노선망이 없으면 지하철만.
     * 최대 환승은 지킬 수 있으면 지키고, 도보 제한은 판단하지 못한다.
     */
    private static Map<String, Trip[]> estimateRoutes(StationData data, List<Estimated> shortlist,
                                                      List<Origins.Origin> origins, List<Participant> ps) {
        List<TransitSearch> searches = new ArrayList<>();   // 출발지마다 한 번만 찾아 모든 후보에 쓴다
        origins.forEach(o -> searches.add(TransitSearch.from(data, o.lat(), o.lng())));
        Map<String, Trip[]> out = new LinkedHashMap<>();
        for (Estimated e : shortlist) {
            Trip[] rs = new Trip[origins.size()];
            for (int i = 0; i < rs.length; i++) {
                GraphRoutes.Route line = GraphRoutes.route(data, origins.get(i), e.area(), searches.get(i),
                        ps.get(i).maxTransfers());
                if (line == null) {   // 중간 역 비교: 노선망으로 이어지지 않는 역
                    rs[i] = new Trip(RouteResult.fail(TransitRouteClient.Status.ROUTE_NOT_FOUND, "추정 경로 없음"),
                            new Origins.Walk(null, Origins.WalkQuality.MISSING), false);
                    continue;
                }
                boolean walkOnly = line.legs().stream().allMatch(l -> l.mode() == Mode.WALKING);
                RouteResult r = new RouteResult(TransitRouteClient.Status.OK, line.minutes(), line.transfers(), null, null,
                        line.legs());
                rs[i] = new Trip(r, walkOnly ? new Origins.Walk(line.minutes(), Origins.WalkQuality.ESTIMATED)
                        : new Origins.Walk(null, Origins.WalkQuality.MISSING), walkOnly);
            }
            out.put(e.area().id(), rs);
        }
        return out;
    }

    /** 기록에 남는 추정 시간을 카드에 보인 예상 시간과 같게 한다. */
    private static List<Estimated> withEstimates(List<Estimated> shortlist, Map<String, Trip[]> routes) {
        return shortlist.stream().map(e -> new Estimated(e.area(), java.util.Arrays.stream(routes.get(e.area().id()))
                .mapToDouble(t -> t.route().ok() ? t.route().minutes() : Double.NaN).toArray(), e.activity())).toList();
    }

    private Map<String, Trip[]> fetchRoutes(List<Estimated> shortlist, List<Origins.Origin> origins,
                                            List<Participant> ps, TransitRouteClient client, AtomicInteger calls,
                                            RecommendationProgress progress) {
        int n = origins.size();
        Map<String, Trip[]> out = new LinkedHashMap<>();
        // 같은 출발 좌표·같은 후보는 한 번만 부른다 (카카오는 경로 후보 전부를 한 응답에 준다, 16.1).
        // 요청 처리 중 메모리에서만 공유하고 저장하지 않는다 (17.4)
        java.util.Set<String> distinctPairs = new java.util.HashSet<>();
        for (Estimated e : shortlist) {
            for (Origins.Origin o : origins) {
                if (o.walkTo(e.area()) > Origins.WALK_ONLY_MINUTES) {
                    distinctPairs.add(pairKey(o, e.area()));
                }
            }
        }
        int needed = distinctPairs.size();
        Map<String, Future<List<RouteResult>>> shared = new java.util.HashMap<>();
        int total = Math.min(needed, props.routeBudget());
        AtomicInteger done = new AtomicInteger();
        AtomicInteger initial = new AtomicInteger();   // 첫 조회 수 (≤ routeBudget, 8.4). calls 는 재시도 포함 전체
        // 재시도는 첫 조회 몫(total)을 미리 떼어 둔 나머지 안에서만 (첫 조회와 동시에 돌아도 합이 예산을 넘지 않게)
        int retryAllowance = Math.max(0, props.jobCallBudget() - total);
        AtomicInteger retries = new AtomicInteger();
        progress.routes(0, total);
        Map<String, Future<List<RouteResult>>[]> futures = new LinkedHashMap<>();
        Semaphore limit = new Semaphore(props.routeConcurrency());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Estimated e : shortlist) {
                @SuppressWarnings("unchecked")
                Future<List<RouteResult>>[] fs = new Future[n];
                for (int i = 0; i < n; i++) {
                    Origins.Origin from = origins.get(i);
                    StationArea to = e.area();
                    if (from.walkTo(to) <= Origins.WALK_ONLY_MINUTES) {
                        fs[i] = java.util.concurrent.CompletableFuture.completedFuture(List.of(walkingRoute(from, to)));
                        continue;
                    }
                    Future<List<RouteResult>> same = shared.get(pairKey(from, to));
                    if (same != null) {
                        fs[i] = same;
                        continue;
                    }
                    if (initial.incrementAndGet() > props.routeBudget()) {
                        initial.decrementAndGet();
                        fs[i] = java.util.concurrent.CompletableFuture.completedFuture(List.of(
                                RouteResult.fail(TransitRouteClient.Status.QUOTA_EXCEEDED, "추천 1회 호출 예산 초과")));
                        continue;
                    }
                    calls.incrementAndGet();
                    fs[i] = pool.submit(() -> {
                        limit.acquire();
                        try {
                            // 후보 경로 전부를 받아 참여자 선호로 고른다 (4.4). 호출은 1회
                            // 도착점은 후보의 상권 중심 (D-36): 역에서 걷는 시간·더 가까운 버스 정류장까지 카카오가 반영
                            List<RouteResult> r = client.routes(from.lat(), from.lng(), to.destLat(), to.destLon());
                            // 일시적 장애는 작업 예산(재시도 포함 50회, 16.3) 안에서 한 번만 다시 시도한다
                            if (r.get(0).status().retryable() && retries.incrementAndGet() <= retryAllowance) {
                                calls.incrementAndGet();
                                r = client.routes(from.lat(), from.lng(), to.destLat(), to.destLon());
                            }
                            return r;
                        } finally {
                            limit.release();
                            progress.routes(done.incrementAndGet(), total);
                        }
                    });
                    shared.put(pairKey(from, to), fs[i]);
                }
                futures.put(e.area().id(), fs);
            }
            Map<String, StationArea> byId = new java.util.HashMap<>();
            shortlist.forEach(e -> byId.put(e.area().id(), e.area()));
            for (Map.Entry<String, Future<List<RouteResult>>[]> f : futures.entrySet()) {
                StationArea to = byId.get(f.getKey());
                Trip[] rs = new Trip[n];
                for (int i = 0; i < n; i++) {
                    List<RouteResult> options;
                    try {
                        options = f.getValue()[i].get();
                    } catch (ExecutionException ex) {
                        options = List.of(RouteResult.fail(TransitRouteClient.Status.API_ERROR, ex.getCause().getMessage()));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        options = List.of(RouteResult.fail(TransitRouteClient.Status.API_ERROR, "중단됨"));
                    }
                    RoutePreference.Choice choice = RoutePreference.choose(options, ps.get(i).preferenceOrDefault());
                    RouteResult r = choice.route();
                    Origins.Origin from = origins.get(i);
                    boolean walkOnly = from.walkTo(to) <= Origins.WALK_ONLY_MINUTES;
                    // 가까운 곳은 카카오가 대중교통 경로를 주지 않는다 → 걸어갈 수 있는 거리면 도보로 본다
                    if (r.status() == TransitRouteClient.Status.ROUTE_NOT_FOUND
                            && from.walkTo(to) <= Origins.WALK_FALLBACK_MINUTES) {
                        r = walkingRoute(from, to);
                        walkOnly = true;
                    }
                    rs[i] = new Trip(r, r.ok() ? Origins.walk(from, to, r, walkOnly)
                            : new Origins.Walk(null, Origins.WalkQuality.MISSING), walkOnly,
                            walkOnly ? null : choice.preferenceScore(), !walkOnly && choice.fallback());
                }
                out.put(f.getKey(), rs);
            }
        }
        return out;
    }

    private static String pairKey(Origins.Origin from, StationArea to) {
        return from.lat() + "," + from.lng() + ">" + to.id();
    }

    /** 걸어가는 경로 (직선거리 추정, 명세서 4.3). */
    private static RouteResult walkingRoute(Origins.Origin from, StationArea to) {
        int minutes = (int) Math.round(from.walkTo(to));
        return new RouteResult(TransitRouteClient.Status.OK, minutes, 0, minutes, null,
                List.of(new RouteLeg(Mode.WALKING, minutes * 60, List.of())));
    }

    private static List<String> blockedBy(List<Participant> ps, Trip[] rs) {
        List<String> blocked = new ArrayList<>();
        for (int i = 0; i < ps.size(); i++) {
            if (!within(ps.get(i), rs[i])) {
                blocked.add(ps.get(i).nickname());
            }
        }
        return blocked;
    }

    /**
     * 이동시간은 카카오 총시간(처음·마지막 도보 포함, 4.3)으로 여유 없이 판단한다.
     * 도보는 처음·마지막 도보가 추정이라 10.5 표대로 판단한다 (제한 + 2분까지 경고와 함께 통과).
     */
    static boolean within(Participant p, Trip t) {
        RouteResult r = t.route();
        if (r.minutes() > p.travelLimit()) {
            return false;
        }
        if (p.maxTransfers() != null && r.transfers() > p.maxTransfers()) {
            return false;
        }
        return Origins.judge(t.walk(), p.maxWalkingMinutes()) != Origins.WalkVerdict.FAIL;
    }

    private static String walkNote(Participant p, Trip t) {
        return switch (Origins.judge(t.walk(), p.maxWalkingMinutes())) {
            case PASS_NEAR_LIMIT -> "도보가 제한(" + p.maxWalkingMinutes() + "분)에 가까울 수 있어요 (추정)";
            case PASS_UNKNOWN -> "도보 시간을 확인하지 못했어요";
            default -> null;
        };
    }

    private static int maxMinutes(Trip[] rs) {
        int m = 0;
        for (Trip t : rs) {
            m = Math.max(m, t.route().minutes());
        }
        return m;
    }

    private static int minMinutes(Trip[] rs) {
        int m = Integer.MAX_VALUE;
        for (Trip t : rs) {
            m = Math.min(m, t.route().minutes());
        }
        return m;
    }

    private record Candidate(StationArea area, Trip[] routes, List<String> blocked, int maxMinutes) {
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
                worst = Math.max(worst, c.routes()[i].route().minutes() - ps.get(i).travelLimit());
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
                times.add(ps.get(i).nickname() + "님 " + nearest.routes()[i].route().minutes() + "분");
            }
        }
        sb.append(String.join(", ", times)).append(" 걸려요.");
        return new RecommendationResult.NoCandidate(nearest.blocked(), nearest.maxMinutes(), sb.toString());
    }

    // ------------------------------------------------------------ 카드

    private static Card card(int rank, Passed<Trip[]> p, List<Participant> ps, List<Origins.Origin> origins,
                             PurposeFit fit,
                             List<RecommendationResult.Benefit> benefits,
                             List<RecommendationResult.VisitCandidate> visits, boolean estimated,
                             RecommendationResult.WalkCourse course) {
        List<ParticipantTravel> travels = new ArrayList<>();
        int min = Integer.MAX_VALUE;
        int max = 0;
        for (int i = 0; i < ps.size(); i++) {
            Trip t = p.payload()[i];
            RouteResult r = t.route();
            travels.add(new ParticipantTravel(ps.get(i).nickname(), r.minutes(), r.transfers(), t.walk().minutes(),
                    ps.get(i).travelLimit(), within(ps.get(i), t), r.legs(),
                    t.walk().quality() == Origins.WalkQuality.ESTIMATED, walkNote(ps.get(i), t),
                    origins.get(i).near(), ps.get(i).preferenceOrDefault().name(), t.preferenceScore(),
                    new RecommendationResult.NearPoint(origins.get(i).nearLat(), origins.get(i).nearLng()), null));
            min = Math.min(min, r.minutes());
            max = Math.max(max, r.minutes());
        }
        int spread = max - min;
        String note = spread > RecommendationRules.SPREAD_NOTE_MINUTES
                ? "이동시간 차이가 커요 (가장 긴 사람 " + max + "분, 가장 짧은 사람 " + min + "분)" : null;
        List<String> blocked = blockedBy(ps, p.payload());
        StationArea a = p.area();
        return new Card(a.id(), a.name(), a.lines(),
                course == null ? RecommendationResult.ArrivalPoint.of(a)
                        : new RecommendationResult.ArrivalPoint(a.destLat(), a.destLon(), "WALK_COURSE", false, null, course),
                rank, benefits,
                new RecommendationResult.Travel(max, spread, note, blocked.isEmpty(), blocked, estimated),
                visits, p.rank(), new RecommendationResult.Scores(course == null ? fit.activity(a) : p.rank()),
                course == null ? fit.metrics(a) : List.of(), travels);
    }

    /** 근거 장소를 먼저, 이어서 목적의 분류 구성대로 최대 5곳 (명세서 10.11: 근거 장소는 이 목록에 포함). */
    static List<RecommendationResult.VisitCandidate> visits(List<Place> evidence, Map<Visit, List<Place>> found,
                                                            Subpurpose purpose) {
        return visits(List.of(), evidence, found, purpose);
    }

    /**
     * 직접 입력 검색어로 찾은 가게 최대 {@link #MAX_KEYWORD_VISITS}곳을 맨 앞에 (D-40), 이어서 근거 장소, 목적의 분류 구성.
     * 근거 장소는 항상 들어가므로 최대 수는 max(5, 검색어 가게 + 근거 장소).
     */
    static List<RecommendationResult.VisitCandidate> visits(List<Place> keyword, List<Place> evidence,
                                                            Map<Visit, List<Place>> found, Subpurpose purpose) {
        LinkedHashMap<String, Place> chosen = new LinkedHashMap<>();
        keyword.stream().limit(MAX_KEYWORD_VISITS).forEach(p -> chosen.putIfAbsent(p.id(), p));
        evidence.forEach(p -> chosen.putIfAbsent(p.id(), p));
        int max = Math.max(MAX_VISITS, chosen.size());
        Map<Visit, Integer> cursor = new EnumMap<>(Visit.class);
        for (Visit k : purpose.visitMix()) {
            if (chosen.size() >= max) {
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
        // 검색어 가게는 맨 앞 그대로, 이어서 목적의 주 분류(visitMix 첫 칸) 장소를 앞에 둔다: 스터디에서 "카페 선택지"
        // 근거 카페가 스터디카페보다 먼저 나오던 문제 (D-58). 근거 장소는 그대로 목록 안에 남는다 (10.11)
        Set<String> keywordIds = keyword.stream().limit(MAX_KEYWORD_VISITS).map(Place::id)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> primary = found.getOrDefault(purpose.visitMix().get(0), List.of()).stream()
                .map(Place::id).collect(java.util.stream.Collectors.toSet());
        List<Place> ordered = new ArrayList<>(chosen.values());
        ordered.sort(java.util.Comparator.comparingInt((Place p) ->
                keywordIds.contains(p.id()) ? 0 : primary.contains(p.id()) ? 1 : 2));   // 안정 정렬
        return ordered.stream().map(p -> new RecommendationResult.VisitCandidate(p.id(), p.name(),
                p.category(), p.address(), walkMinutes(p.distanceMeters()), true, p.placeUrl(), UNVERIFIED,
                p.detailCategory() == null || p.detailCategory().equals(p.category()) ? null : p.detailCategory(),
                p.phone())).toList();
    }

    static int walkMinutes(double meters) {
        return (int) Math.max(1, Math.round(meters * 1.3 / 75));
    }

    private RecommendationResult result(String status, Subpurpose purpose, StationData data, List<Card> cards,
                                               String summary, RecommendationResult.NoCandidate none,
                                               List<Warning> warnings, boolean estimated, int routeCalls,
                                               int placeCalls, RecommendationResult.Midpoint midpoint) {
        return result(status, purpose, data, cards, summary, none, warnings, estimated, routeCalls, placeCalls,
                midpoint, null);
    }

    private RecommendationResult result(String status, Subpurpose purpose, StationData data, List<Card> cards,
                                               String summary, RecommendationResult.NoCandidate none,
                                               List<Warning> warnings, boolean estimated, int routeCalls,
                                               int placeCalls, RecommendationResult.Midpoint midpoint,
                                               List<Card> nearbyCards) {
        return new RecommendationResult(status, purpose.name(),
                new RecommendationResult.Versions(Subpurpose.POLICY_VERSION, Subpurpose.SCORING_VERSION,
                        data.graph().version(), data.analysisVersion(), data.dataAsOf()),
                withDistricts(cards, data), summary, none, warnings,
                new RecommendationResult.Usage(estimated ? "estimate" : "kakao", routeCalls, props.routeBudget(), placeCalls),
                midpoint, withDistricts(nearbyCards, data));
    }

    /** 카드에 도착점 상권 특징을 붙인다 (D-39). 연결된 상권이 없으면 그대로. */
    static List<Card> withDistricts(List<Card> cards, StationData data) {
        if (cards == null) {
            return null;
        }
        return cards.stream().map(c -> c.withDistrict(RecommendationResult.District.of(data.profile(c.candidateAreaId()))))
                .toList();
    }
}
