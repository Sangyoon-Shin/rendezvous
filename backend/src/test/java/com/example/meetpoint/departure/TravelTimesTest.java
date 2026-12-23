package com.example.meetpoint.departure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.meeting.MeetingRepository.Location;
import com.example.meetpoint.meeting.MeetingRepository.Participant;
import com.example.meetpoint.recommendation.RecommendationJobService;
import com.example.meetpoint.transit.client.TransitRouteClient;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 확정 장소 이동 시간 얻기 (research R1, D-82): 캐시 · 출발지 변경 · 출발지 없음 · 추정 모드. 외부 호출 없음. */
class TravelTimesTest {

    private static final String STATION = "SG1";
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger limits = new AtomicInteger();
    private RecommendationJobService jobs;
    private DepartureRepository repo;
    private StationDataRepository stations;
    private final TransitRouteClient client = (fromLat, fromLon, toLat, toLon) -> {
        calls.incrementAndGet();
        return RouteResult.ok(fromLat > 37.55 ? 40 : 55, 1, 5);
    };

    @BeforeEach
    void setUp() {
        jobs = mock(RecommendationJobService.class);
        when(jobs.get(anyString())).thenThrow(new RuntimeException("만료"));
        repo = mock(DepartureRepository.class);
        stations = mock(StationDataRepository.class);
        StationData data = mock(StationData.class);
        when(stations.get()).thenReturn(data);
        when(data.area(STATION)).thenReturn(new StationArea(STATION, "홍대입구", List.of(), 37.557, 126.924, "", Map.of()));
    }

    private static Participant person(long id, String name, int version) {
        return new Participant(id, 1, name, "○○역 근처", "OPTIMAL", 60, null, null, version, true, false, false);
    }

    private TravelTimes.Lookup lookup(TravelTimes t, List<Participant> ps, Map<Long, Location> locs) {
        return t.lookup(1, "rec1", STATION, "홍대입구", ps, locs, limits::incrementAndGet);
    }

    @Test
    void 경로는_한_번만_조회하고_캐시를_쓴다() {
        TravelTimes t = new TravelTimes(jobs, repo, stations, () -> client, false, Clock.systemUTC());
        List<Participant> ps = List.of(person(10, "가영", 1), person(11, "나영", 1), person(12, "다영", 1));
        Map<Long, Location> locs = Map.of(10L, new Location(37.56, 126.92, 1), 11L, new Location(37.50, 127.02, 1));

        TravelTimes.Lookup first = lookup(t, ps, locs);
        assertThat(first.source()).isEqualTo(TravelTimes.Source.ROUTE);
        assertThat(first.routeCalls()).isEqualTo(2);
        assertThat(limits.get()).isEqualTo(1);   // 요청 제한은 실제 조회 때 한 번
        assertThat(first.byParticipant().get(10L).minutes()).isEqualTo(40);
        assertThat(first.byParticipant().get(11L).minutes()).isEqualTo(55);
        assertThat(first.byParticipant().get(12L).status()).isEqualTo(TravelTimes.Status.NO_ORIGIN);

        TravelTimes.Lookup again = lookup(t, ps, locs);
        assertThat(again.routeCalls()).isZero();
        assertThat(calls.get()).isEqualTo(2);
        assertThat(limits.get()).isEqualTo(1);

        // 출발지를 바꾸면(version) 그 사람만 다시 조회
        TravelTimes.Lookup moved = lookup(t, List.of(person(10, "가영", 2), person(11, "나영", 1)), locs);
        assertThat(moved.routeCalls()).isEqualTo(1);
    }

    @Test
    void 키가_없으면_조회_실패로_표시() {
        TravelTimes t = new TravelTimes(jobs, repo, stations, () -> null, false, Clock.systemUTC());
        TravelTimes.Lookup r = lookup(t, List.of(person(10, "가영", 1)), Map.of(10L, new Location(37.56, 126.92, 1)));
        assertThat(r.byParticipant().get(10L).status()).isEqualTo(TravelTimes.Status.ROUTE_FAILED);
        assertThat(limits.get()).isZero();
    }

    @Test
    void 추정_모드는_추천_기록의_추정값() {
        when(repo.estimatedMinutes("rec1", STATION)).thenReturn(Optional.of(Map.of(10L, 37.6)));
        TravelTimes t = new TravelTimes(jobs, repo, stations, () -> client, true, Clock.systemUTC());
        TravelTimes.Lookup r = lookup(t, List.of(person(10, "가영", 1), person(11, "나영", 1)), Map.of());
        assertThat(r.source()).isEqualTo(TravelTimes.Source.ESTIMATE);
        assertThat(r.byParticipant().get(10L).minutes()).isEqualTo(38);
        assertThat(r.byParticipant().get(10L).estimated()).isTrue();
        assertThat(r.byParticipant().get(11L).status()).isEqualTo(TravelTimes.Status.ROUTE_FAILED);
        assertThat(calls.get()).isZero();
    }

    /** D-109: 한도가 차면 지금 출발지에서 노선망 추정으로 채우고, 5분 뒤 다시 조회해 실제 시간으로 돌아온다. */
    @Test
    void 한도가_차면_지하철_추정으로_채우고_풀리면_실제로_돌아온다() {
        StationArea a = new StationArea("SGA", "출발", List.of("1호선"), 37.55, 126.90, "서울특별시", Map.of());
        StationArea b = new StationArea(STATION, "홍대입구", List.of("1호선"), 37.55, 127.00, "서울특별시", Map.of());
        SubwayGraph graph = new SubwayGraph(List.of(new SubwayGraph.Hub("A", "L1", "1호선", "출발", "SGA"),
                new SubwayGraph.Hub("B", "L1", "1호선", "홍대입구", STATION)),
                List.of(new SubwayGraph.EdgeRow("A", "B", 20, false)), "test");
        when(stations.get()).thenReturn(new StationData(graph, Map.of("SGA", a, STATION, b), "서울", "", "test"));
        AtomicBoolean spent = new AtomicBoolean(true);
        TransitRouteClient limited = (fromLat, fromLon, toLat, toLon) -> spent.get()
                ? RouteResult.fail(TransitRouteClient.Status.QUOTA_EXCEEDED, "한도") : RouteResult.ok(31, 0, 0);
        Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-12-23T14:58:00Z");
        when(clock.instant()).thenReturn(now);
        TravelTimes t = new TravelTimes(jobs, repo, stations, () -> limited, false, clock);
        List<Participant> ps = List.of(person(10, "가영", 1), person(11, "나영", 1));
        Map<Long, Location> locs = Map.of(10L, new Location(37.55, 126.90, 1),
                11L, new Location(35.10, 129.00, 1));   // 나영은 추천 범위 밖

        TravelTimes.Lookup r = lookup(t, ps, locs);
        assertThat(r.source()).isEqualTo(TravelTimes.Source.ESTIMATE);
        assertThat(r.routeCalls()).isZero();
        assertThat(r.byParticipant().get(10L)).isEqualTo(new TravelTimes.Travel(TravelTimes.Status.OK, 23, true));   // 대기 3 + 탑승 20
        assertThat(r.byParticipant().get(11L).status()).isEqualTo(TravelTimes.Status.ROUTE_FAILED);

        spent.set(false);
        when(clock.instant()).thenReturn(now.plus(TravelTimes.FAILURE_TTL).plusSeconds(1));
        TravelTimes.Lookup back = lookup(t, List.of(person(10, "가영", 1)), locs);
        assertThat(back.source()).isEqualTo(TravelTimes.Source.ROUTE);
        assertThat(back.byParticipant().get(10L)).isEqualTo(new TravelTimes.Travel(TravelTimes.Status.OK, 31, false));
    }
}
