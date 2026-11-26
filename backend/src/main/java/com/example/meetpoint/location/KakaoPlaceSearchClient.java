package com.example.meetpoint.location;

import com.example.meetpoint.common.kakao.KakaoHttp;
import com.example.meetpoint.purpose.Subpurpose.Visit;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 카카오 장소 검색. 음식점(FD6)·카페(CE7)는 카테고리 검색, 주점은 카카오에 별도 카테고리가 없어 키워드 "술집" 검색.
 * 정확도순으로 받아 인기 있는 가게가 앞에 오게 한다.
 */
@Component
public class KakaoPlaceSearchClient implements PlaceSearchClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoPlaceSearchClient.class);

    private final KakaoHttp http;

    public KakaoPlaceSearchClient(KakaoHttp http) {
        this.http = http;
    }

    @Override
    public List<Place> search(Visit kind, double lat, double lon, int radiusMeters) {
        if (!http.configured()) {
            return List.of();
        }
        String common = "&x=" + lon + "&y=" + lat + "&radius=" + radiusMeters + "&sort=accuracy&size=15";
        String path = switch (kind) {
            case RESTAURANT -> "/v2/local/search/category.json?category_group_code=FD6" + common;
            case CAFE -> "/v2/local/search/category.json?category_group_code=CE7" + common;
            case BAR -> "/v2/local/search/keyword.json?query="
                    + URLEncoder.encode("술집", StandardCharsets.UTF_8) + common;
        };
        return call(path, body -> parse(kind, body));
    }

    /** 검색어 검색 (D-40): 업종을 거르지 않고, 분류는 카카오 분류의 마지막 단계(예: 노래방, 육류,고기)로 보여 준다. */
    @Override
    public List<Place> searchKeyword(String query, double lat, double lon, int radiusMeters) {
        if (!http.configured() || query == null || query.isBlank()) {
            return List.of();
        }
        String path = "/v2/local/search/keyword.json?query=" + URLEncoder.encode(query.trim(), StandardCharsets.UTF_8)
                + "&x=" + lon + "&y=" + lat + "&radius=" + radiusMeters + "&sort=accuracy&size=15";
        return call(path, KakaoPlaceSearchClient::parseKeyword);
    }

    private List<Place> call(String path, java.util.function.Function<JsonNode, List<Place>> parser) {
        try {
            KakaoHttp.Response r = http.get(path);
            if (r.status() >= 400 || r.body() == null) {
                log.warn("Kakao place search failed: HTTP {}", r.status());
                return List.of();
            }
            return parser.apply(r.body());
        } catch (KakaoHttp.KakaoCallException e) {
            log.warn("Kakao place search failed: {}", e.getMessage());
            return List.of();
        }
    }

    static List<Place> parse(Visit kind, JsonNode body) {
        return parse(body, categoryName -> fits(kind, categoryName), false);
    }

    static List<Place> parseKeyword(JsonNode body) {
        return parse(body, categoryName -> true, true);
    }

    private static List<Place> parse(JsonNode body, java.util.function.Predicate<String> accept, boolean lastCategory) {
        List<Place> out = new ArrayList<>();
        for (JsonNode d : body.path("documents")) {
            String categoryName = d.path("category_name").asString("");
            if (!accept.test(categoryName)) {
                continue;
            }
            String[] parts = categoryName.split(">");
            String category = lastCategory ? parts[parts.length - 1].trim()
                    : parts.length >= 2 ? parts[1].trim() : categoryName.trim();
            String detail = parts[parts.length - 1].trim();
            String address = d.path("road_address_name").asString("");
            if (address.isBlank()) {
                address = d.path("address_name").asString("");
            }
            double distance;
            try {
                distance = Double.parseDouble(d.path("distance").asString("0"));
            } catch (NumberFormatException e) {
                distance = 0;
            }
            String phone = d.path("phone").asString("");
            out.add(new Place("kakao:" + d.path("id").asString(""), d.path("place_name").asString(""), category,
                    detail, address, distance, d.path("place_url").asString(null), phone.isBlank() ? null : phone,
                    coordinate(d.path("y").asString("")), coordinate(d.path("x").asString(""))));
        }
        return out;
    }

    private static Double coordinate(String raw) {
        try {
            double v = Double.parseDouble(raw);
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 상권 지표와 같은 기준으로 분류한다 (pipeline/places/station_metrics.py): 음식점에서 술집·카페·간식(빵·디저트)·
     * 구내식당 제외, 주점은 술집만, 카페는 카페만. 카테고리 검색에도 여가시설 등이 섞여 들어와 직접 거른다.
     */
    static boolean fits(Visit kind, String categoryName) {
        if (!categoryName.startsWith("음식점")) {
            return false;
        }
        boolean bar = categoryName.contains("술집");
        boolean cafe = categoryName.contains("카페");
        return switch (kind) {
            case BAR -> bar;
            case CAFE -> cafe;
            case RESTAURANT -> !bar && !cafe && !categoryName.contains("간식") && !categoryName.contains("구내식당");
        };
    }
}
