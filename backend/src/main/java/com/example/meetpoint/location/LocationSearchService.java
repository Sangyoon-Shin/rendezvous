package com.example.meetpoint.location;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.area.StationDataRepository;
import com.example.meetpoint.common.kakao.KakaoHttp;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 출발지 검색 (명세서 3.4, 18.1 GET /api/locations/search). 서버가 카카오를 대신 호출한다(키 보호).
 *
 * <p>역을 먼저 권한다 (15.2): 우리 역 목록에서 이름이 맞는 역 → 카카오 장소 검색 → 카카오 주소 검색 순.
 * 추천 범위(수도권: 서울·경기·인천, D-34) 밖의 결과는 뺀다. 검색어와 결과는 저장·로그하지 않는다.
 */
@Service
public class LocationSearchService {

    private static final Logger log = LoggerFactory.getLogger(LocationSearchService.class);
    private static final int MAX_STATIONS = 4;
    private static final int MAX_RESULTS = 10;

    private final StationDataRepository repository;
    private final KakaoHttp http;

    public LocationSearchService(StationDataRepository repository, KakaoHttp http) {
        this.repository = repository;
        this.http = http;
    }

    /**
     * @param kind       STATION | PLACE | ADDRESS
     * @param stationId  역이면 우리 역 id
     * @param nearStation 가장 가까운 역 이름 (공유용 표시, 평가 기록용)
     */
    public record LocationOption(String kind, String label, String detail, double lat, double lng, String stationId,
                                 String nearStation) {
    }

    public List<LocationOption> search(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.strip();
        if (query.isEmpty()) {
            return List.of();
        }
        StationData data = repository.get();
        Map<String, LocationOption> out = new LinkedHashMap<>();
        String q = normalize(query);
        data.all().stream()
                .filter(a -> data.inRegion(a) && a.hasMetrics())
                .filter(a -> normalize(a.name()).startsWith(q) || normalize(a.name()).startsWith(stripStation(q)))
                // "잠실"을 치면 잠실(송파구청)이 잠실나루보다 먼저: 괄호 앞 이름이 검색어와 같은 역 → 짧은 이름 순
                .sorted(Comparator.comparing((StationArea a) -> !baseName(a.name()).equals(q)
                                && !baseName(a.name()).equals(stripStation(q)))
                        .thenComparing(a -> baseName(a.name()).length())
                        .thenComparing(StationArea::name))
                .limit(MAX_STATIONS)
                .forEach(a -> out.put("station:" + a.id(), new LocationOption("STATION", a.name(),
                        String.join(" · ", a.lines()), a.lat(), a.lon(), a.id(), a.name())));
        if (http.configured()) {
            for (LocationOption o : kakao(query, data)) {
                if (out.size() >= MAX_RESULTS) {
                    break;
                }
                out.putIfAbsent(o.kind() + ":" + o.label() + ":" + o.detail(), o);
            }
        }
        return List.copyOf(out.values());
    }

    private List<LocationOption> kakao(String query, StationData data) {
        String q = URLEncoder.encode(query, StandardCharsets.UTF_8);
        List<LocationOption> found = new ArrayList<>();
        try {
            KakaoHttp.Response places = http.get("/v2/local/search/keyword.json?query=" + q + "&size=10");
            if (places.status() < 400 && places.body() != null) {
                for (JsonNode d : places.body().path("documents")) {
                    String address = d.path("road_address_name").asString("");
                    if (address.isBlank()) {
                        address = d.path("address_name").asString("");
                    }
                    if ("SW8".equals(d.path("category_group_code").asString(""))) {
                        continue;   // 지하철역은 우리 역 목록으로 보여 준다
                    }
                    option("PLACE", d.path("place_name").asString(""), address, d, data).ifPresent(found::add);
                }
            }
            KakaoHttp.Response addresses = http.get("/v2/local/search/address.json?query=" + q + "&size=5");
            if (addresses.status() < 400 && addresses.body() != null) {
                for (JsonNode d : addresses.body().path("documents")) {
                    String name = d.path("address_name").asString("");
                    option("ADDRESS", name, d.path("road_address").path("address_name").asString(""), d, data)
                            .ifPresent(found::add);
                }
            }
        } catch (KakaoHttp.KakaoCallException e) {
            log.warn("Kakao location search failed: {}", e.getMessage());
        }
        return found;
    }

    private static java.util.Optional<LocationOption> option(String kind, String label, String detail, JsonNode d,
                                                             StationData data) {
        double lat;
        double lng;
        try {
            lat = Double.parseDouble(d.path("y").asString(""));
            lng = Double.parseDouble(d.path("x").asString(""));
        } catch (NumberFormatException e) {
            return java.util.Optional.empty();
        }
        // 장소는 detail 이 주소, 주소 검색은 label 이 지번 주소 (둘 다 시·도로 시작)
        if (!data.inRegionAddress(detail) && !data.inRegionAddress(label)) {
            return java.util.Optional.empty();   // 추천 범위(수도권) 밖
        }
        String near = data.all().stream().filter(data::inRegion)
                .min(Comparator.comparingDouble((StationArea a) -> StationArea.distanceMeters(lat, lng, a.lat(), a.lon())))
                .map(StationArea::name).orElse(null);
        return java.util.Optional.of(new LocationOption(kind, label, detail, lat, lng, null, near));
    }

    private static String normalize(String s) {
        return s.replaceAll("\\s", "").toLowerCase();
    }

    /** "잠실(송파구청)" → "잠실" (정규화된 형태) */
    private static String baseName(String name) {
        return normalize(name.replaceFirst("\\(.*\\)$", ""));
    }

        private static String stripStation(String q) {
        return q.endsWith("역") && q.length() > 1 ? q.substring(0, q.length() - 1) : q;
    }
}
