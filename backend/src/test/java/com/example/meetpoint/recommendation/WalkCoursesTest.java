package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.CustomPurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WalkCoursesTest {
    @Test
    void ranksActualCourseDestinationsWithinBothTheIndividualLimitAndTravelWindow() {
        Map<String, StationArea> stations = Map.of(
                "G0212", station("G0212", 127.11274), "G0525", station("G0525", 127.100),
                "G0050", station("G0050", 127.00467), "G0334", station("G0334", 126.635),
                "X", station("X", 126.9));
        var hubs = stations.keySet().stream().map(id -> new SubwayGraph.Hub(id, "A", "A", id, id)).toList();
        var edges = stations.keySet().stream().filter(id -> !id.equals("X"))
                .map(id -> new SubwayGraph.EdgeRow("X", id, 10, false)).toList();
        var data = new StationData(new SubwayGraph(hubs, edges, "test"), stations, "서울", "test", "test");
        var participants = List.of(new Participant("첫 사람", "X", 45, null, null),
                new Participant("두 번째", "X", 45, null, null));
        var request = new PrototypeRecommendationRequest(Subpurpose.SOCIAL_GENERAL, participants,
                new CustomPurpose("walk", "공원", "DICTIONARY"));
        var service = new PrototypeRecommendationService(null, null, Fixtures.places(),
                new RecommendationProperties("서울", "kakao", 40, 4));
        var result = service.recommend(request, data, (fromLat, fromLon, toLat, toLon) -> {
            if (toLon == 127.11323) return RouteResult.ok(25, 0, 0);
            if (toLon == 127.10430) return RouteResult.ok(37, 0, 0);
            if (toLon == 126.99781) return RouteResult.ok(41, 0, 0);
            if (toLon == 126.63023) return RouteResult.ok(46, 0, 0);
            throw new AssertionError("Unexpected destination " + toLon);
        });
        assertThat(result.recommendations()).extracting(card -> card.arrivalPoint().walkCourse().name())
                .containsExactly("석촌호수 둘레길", "올림픽공원 호반의 길");
        var first = result.recommendations().getFirst();
        assertThat(first.arrivalPoint().walkCourse().meetingPoint()).isEqualTo("석촌호수 송파관광정보센터 앞");
        assertThat(first.travel().maxMinutes()).isEqualTo(37);
        assertThat(result.usage().placeSearchCalls()).isZero();
    }

    private static StationArea station(String id, double lon) {
        return new StationArea(id, id, List.of("A"), 37.51, lon, "서울 테스트", Map.of());
    }
}
