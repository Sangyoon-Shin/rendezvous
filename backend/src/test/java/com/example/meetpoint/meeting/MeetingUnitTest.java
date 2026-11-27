package com.example.meetpoint.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.security.Tokens;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.transit.client.TransitRouteClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 토큰·요청 제한·경로 상세 가리기 (명세서 15장). */
class MeetingUnitTest {

    @Test
    void tokensAreLongRandomAndStoredAsHash() {
        String a = Tokens.newToken();
        String b = Tokens.newToken();
        assertThat(a).isNotEqualTo(b).hasSize(43).matches("[A-Za-z0-9_-]+");   // 256비트, 로그에서 가려지는 길이
        assertThat(Tokens.hash(a)).hasSize(64).isNotEqualTo(a).isEqualTo(Tokens.hash(a));
        assertThat(Tokens.bearer("Bearer " + a)).isEqualTo(a);
        assertThat(Tokens.bearer("bearer " + a)).isEqualTo(a);
        assertThat(Tokens.bearer("Basic xyz")).isNull();
        assertThat(Tokens.bearer(null)).isNull();
        assertThat(Tokens.bearer("Bearer ")).isNull();
    }

    @Test
    void rateLimiterBlocksAfterLimitPerIpAndAction() {
        var limiter = new com.example.meetpoint.common.security.RateLimiter();
        for (int i = 0; i < 20; i++) {
            limiter.check(com.example.meetpoint.common.security.RateLimiter.Action.CREATE_MEETING, "1.1.1.1");
        }
        assertThatThrownBy(() -> limiter.check(com.example.meetpoint.common.security.RateLimiter.Action.CREATE_MEETING,
                "1.1.1.1")).isInstanceOf(BusinessException.class);
        limiter.check(com.example.meetpoint.common.security.RateLimiter.Action.CREATE_MEETING, "2.2.2.2");   // 다른 IP
        limiter.check(com.example.meetpoint.common.security.RateLimiter.Action.JOIN_MEETING, "1.1.1.1");     // 다른 동작
    }

    @Test
    void privateRouteRequiresParticipantIdentityAndInputVersionFromTheJob() {
        var versions = Map.of(7L, 1);
        var original = participant(7, 10, 1);
        assertThat(MeetingService.canViewSnapshotRoute(original, 10, versions)).isTrue();
        assertThat(MeetingService.canViewSnapshotRoute(participant(42, 10, 1), 10, versions)).isFalse();
        assertThat(MeetingService.canViewSnapshotRoute(participant(7, 10, 2), 10, versions)).isFalse();
        assertThat(MeetingService.canViewSnapshotRoute(original, 11, versions)).isFalse();
        assertThat(MeetingService.canViewSnapshotRoute(original, 10, null)).isFalse();
    }

    private static MeetingRepository.Participant participant(long id, long meetingId, int version) {
        return new MeetingRepository.Participant(id, meetingId, "참여자", "역 근처", "OPTIMAL", 60,
                null, null, version, true, false);
    }

    private static TransitRouteClient.RouteLeg leg(TransitRouteClient.Mode mode, double lat) {
        return new TransitRouteClient.RouteLeg(mode, 300,
                List.of(new TransitRouteClient.RoutePoint(lat, 127.0), new TransitRouteClient.RoutePoint(lat + 0.01, 127.01)));
    }

    @Test
    void othersRouteShowsOnlyTransitLegsNotTheWalkFromHome() {
        // 집(37.10) → 도보 → 지하철 → 환승 도보 → 버스 → 도보 → 도착
        var home = leg(TransitRouteClient.Mode.WALKING, 37.10);
        var subway = leg(TransitRouteClient.Mode.SUBWAY, 37.20);
        var transfer = leg(TransitRouteClient.Mode.WALKING, 37.30);
        var bus = leg(TransitRouteClient.Mode.BUS, 37.40);
        var last = leg(TransitRouteClient.Mode.WALKING, 37.50);
        var legs = List.of(home, subway, transfer, bus, last);
        var near = new RecommendationResult.NearPoint(37.21, 127.0);
        var mine = new RecommendationResult.ParticipantTravel("나", 30, 1, 7, 60, true, legs, true, null,
                "시청역 근처", "BUS_FIRST", 100.0, near, null);
        var other = new RecommendationResult.ParticipantTravel("너", 35, 1, 9, 60, true, legs, true, "도보 주의",
                "강남역 근처", "OPTIMAL", 100.0, near, null);
        var added = new RecommendationResult.ParticipantTravel("주최자가 넣은 사람", 40, 1, 5, 60, true, legs, true, null,
                "사당역 근처", "OPTIMAL", 100.0, near, null);
        var card = new RecommendationResult.Card("G1", "역", List.of(), null, 1, List.of(), null, List.of(), 90, null,
                List.of(), List.of(mine, other, added));
        var r = new RecommendationResult("DONE", "DINING_MEAL", null, List.of(card), null, null, List.of(), null, null);

        var asMe = MeetingService.hideOthersRoutes(r, "나").recommendations().get(0).participants();
        assertThat(asMe.get(0).legs()).containsExactlyElementsOf(legs);
        assertThat(asMe.get(0).routeScope()).isEqualTo("FULL");
        assertThat(asMe.get(0).walkingMinutes()).isEqualTo(7);
        // 다른 사람: 처음·마지막 도보(집·도착 좌표)를 빼고 탑승 구간과 그 사이 환승 도보만 (D-59)
        assertThat(asMe.get(1).legs()).containsExactly(subway, transfer, bus);
        assertThat(asMe.get(1).routeScope()).isEqualTo("TRANSIT_ONLY");
        assertThat(asMe.get(1).walkingMinutes()).isNull();
        assertThat(asMe.get(1).walkNote()).isNull();
        assertThat(asMe.get(1).durationMinutes()).isEqualTo(35);
        assertThat(asMe.get(1).originNear()).isEqualTo("강남역 근처");
        assertThat(asMe.get(1).nearPoint()).isEqualTo(near);   // 지도 표시는 역 좌표
        assertThat(asMe.get(1).legs()).flatExtracting(TransitRouteClient.RouteLeg::points)
                .noneMatch(p -> p.lat() == 37.10 || p.lat() == 37.50);

        // 공유 링크만 가진 사람: 다른 사람 경로는 아예 안 보인다 (D-35)
        var asGuest = MeetingService.hideOthersRoutes(r, null).recommendations().get(0).participants();
        assertThat(asGuest).allSatisfy(t -> assertThat(t.legs()).isNull());

        var bothVisible = MeetingService.hideRoutesExcept(r, java.util.Set.of("나", "너"))
                .recommendations().get(0).participants();
        assertThat(bothVisible).allSatisfy(t -> assertThat(t.legs()).isNotEmpty());
        assertThat(bothVisible.get(1).routeScope()).isEqualTo("FULL");

        // "가까운 곳" 보기 카드도 같은 규칙으로 가린다 (D-38)
        var withNearby = new RecommendationResult("DONE", "DINING_MEAL", null, List.of(card), null, null, List.of(),
                null, null, List.of(card));
        var nearbyAsMe = MeetingService.hideOthersRoutes(withNearby, "나").nearbyRecommendations().get(0).participants();
        assertThat(nearbyAsMe.get(0).legs()).containsExactlyElementsOf(legs);
        assertThat(nearbyAsMe.get(1).legs()).containsExactly(subway, transfer, bus);

        // 주최자가 볼 때: 주최자가 직접 넣은 참여자는 전체 경로
        var asHost = MeetingService.hideOthersRoutes(r, null, java.util.Set.of("주최자가 넣은 사람"))
                .recommendations().get(0).participants();
        assertThat(asHost.get(2).legs()).containsExactlyElementsOf(legs);
        assertThat(asHost.get(1).routeScope()).isEqualTo("TRANSIT_ONLY");

        // 걸어서만 가는 사람은 탑승 구간이 없다
        assertThat(MeetingService.transitOnly(List.of(home))).isEmpty();
        assertThat(MeetingService.transitOnly(null)).isEmpty();
    }

    @Test
    void consentedRoutesVisibleOnlyToMembersAndOnlyForSnapshotInput() {
        var versions = Map.of(1L, 1, 2L, 1, 3L, 1);
        var me = shared(1, "나", 1, false);
        var sharer = shared(2, "공개", 1, true);
        var privateOne = shared(3, "비공개", 1, false);
        var changedSharer = shared(4, "나중에 바꿈", 2, true);   // 실행 후 입력이 바뀜 (스냅샷에 없음)
        var current = List.of(me, sharer, privateOne, changedSharer);

        assertThat(MeetingService.visibleRouteOwners(me, true, current, 10, versions))
                .containsExactlyInAnyOrder("나", "공개");
        // 주최자만(참여자 아님): 공개 동의한 사람만
        assertThat(MeetingService.visibleRouteOwners(null, true, current, 10, versions)).containsExactly("공개");
        // 공유 링크만 가진 사람: 아무 경로도 안 보임
        assertThat(MeetingService.visibleRouteOwners(null, false, current, 10, versions)).isEmpty();
        // 입력이 바뀐 공개자: 지난 결과의 경로는 그 사람의 현재 입력이 아니므로 안 보임
        assertThat(MeetingService.visibleRouteOwners(me, true, current, 10, Map.of(1L, 1, 4L, 1)))
                .containsExactly("나");
    }

    @Test
    void hostSeesFullRoutesOfParticipantsTheyAddedPlusConsentedOnes() {
        var versions = Map.of(1L, 1, 2L, 1, 3L, 1);
        var sharer = shared(1, "공개", 1, true);
        var added = new MeetingRepository.Participant(2, 10, "주최자가 넣음", "역 근처", "OPTIMAL", 60, null, null, 1,
                true, false, true);
        var linkJoined = shared(3, "링크 참여", 1, false);
        var current = List.of(sharer, added, linkJoined);
        // 주최자가 볼 때 (D-59 + D-35)
        assertThat(MeetingService.visibleRouteOwners(null, true, true, current, 10, versions))
                .containsExactlyInAnyOrder("공개", "주최자가 넣음");
        // 다른 참여자가 볼 때: 주최자가 넣은 사람은 전체가 아니라 탑승 구간만
        assertThat(MeetingService.visibleRouteOwners(linkJoined, true, false, current, 10, versions))
                .containsExactlyInAnyOrder("공개", "링크 참여");
    }

    private static MeetingRepository.Participant shared(long id, String name, int version, boolean shareRoute) {
        return new MeetingRepository.Participant(id, 10, name, "역 근처", "OPTIMAL", 60, null, null, version, true,
                shareRoute);
    }
}
