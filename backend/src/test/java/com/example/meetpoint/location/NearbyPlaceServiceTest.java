package com.example.meetpoint.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.location.PlaceSearchClient.Place;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 추천 역 근처 장소 검색 (R-43). */
class NearbyPlaceServiceTest {

    private static final StationData DATA = new StationData(new SubwayGraph(List.of(), List.of(), "test"),
            Map.of("A", new StationArea("A", "부평", List.of("1호선"), 37.49, 126.72, "인천광역시 부평구", Map.of()),
                    "B", new StationArea("B", "춘천", List.of("경춘선"), 37.88, 127.71, "강원특별자치도 춘천시", Map.of())),
            "서울,경기,인천", "2026-09", "test");

    private final List<String> calls = new ArrayList<>();

    private PlaceSearchClient client(List<Place> result) {
        return new PlaceSearchClient() {
            @Override
            public List<Place> search(com.example.meetpoint.purpose.Subpurpose.Visit kind, double lat, double lon,
                                      int radius) {
                return List.of();
            }

            @Override
            public List<Place> searchKeyword(String query, double lat, double lon, int radius) {
                calls.add(query + "@" + lat + "," + lon + "/" + radius);
                return result;
            }
        };
    }

    @Test
    void searchesAroundTheStationAndKeepsPhoneAndLink() {
        Place p = new Place("kakao:1", "코인노래방", "노래방", "노래방", "인천 부평구 1", 300, "http://place.map.kakao.com/1",
                "032-000-0000", 37.491, 126.723);
        var service = new NearbyPlaceService(() -> DATA, client(List.of(p)), () -> true);

        var r = service.search("A", "  노래방 ");

        assertThat(calls).containsExactly("노래방@37.49,126.72/500");
        assertThat(r.status()).isEqualTo("OK");
        assertThat(r.areaName()).isEqualTo("부평");
        assertThat(r.places()).singleElement().satisfies(x -> {
            assertThat(x.name()).isEqualTo("코인노래방");
            assertThat(x.phone()).isEqualTo("032-000-0000");
            assertThat(x.placeUrl()).isEqualTo("http://place.map.kakao.com/1");
            assertThat(x.walkMinutes()).isEqualTo(5);
            assertThat(x.lat()).isEqualTo(37.491);
            assertThat(x.lng()).isEqualTo(126.723);
        });
    }

    @Test
    void emptyResultSaysNoneOrUnavailable() {
        assertThat(new NearbyPlaceService(() -> DATA, client(List.of()), () -> true).search("A", "볼링장").status())
                .isEqualTo("NONE");
        assertThat(new NearbyPlaceService(() -> DATA, client(List.of()), () -> false).search("A", "볼링장").status())
                .isEqualTo("UNAVAILABLE");
    }

    @Test
    void rejectsUnknownOrOutOfRegionStationAndBadQuery() {
        var service = new NearbyPlaceService(() -> DATA, client(List.of()), () -> true);
        assertThatThrownBy(() -> service.search("X", "카페")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.search("B", "카페")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.search("A", " ")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.search("A", "가".repeat(31))).isInstanceOf(BusinessException.class);
        assertThat(calls).isEmpty();
    }
}
