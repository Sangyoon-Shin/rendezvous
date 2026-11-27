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
            case BAR -> keyword("술집", common);
            // 여가 (D-58): 카카오에 카테고리 코드가 없어 키워드로 찾고 category_name 으로 거른다
            case KARAOKE -> keyword("노래방", common);
            case STUDY -> keyword("스터디카페", common);
            case BILLIARDS -> keyword("당구장", common);
            case BOWLING -> keyword("볼링장", common);
            case BOARDGAME -> keyword("보드게임카페", common);
            case ESCAPE -> keyword("방탈출", common);
        };
        try {
            KakaoHttp.Response r = http.get(path);
            if (r.status() >= 400 || r.body() == null) {
                log.warn("Kakao place search failed: HTTP {}", r.status());
                return List.of();
            }
            return parse(kind, r.body());
        } catch (KakaoHttp.KakaoCallException e) {
            log.warn("Kakao place search failed: {}", e.getMessage());
            return List.of();
        }
    }

    static List<Place> parse(Visit kind, JsonNode body) {
        List<Place> out = new ArrayList<>();
        for (JsonNode d : body.path("documents")) {
            String categoryName = d.path("category_name").asString("");
            if (!fits(kind, categoryName)) {
                continue;
            }
            String[] parts = categoryName.split(">");
            // 여가 업소는 카카오 2단계 분류("여가시설", "전문대행")가 막연해 종류 이름으로 보여 준다 (D-58)
            String category = LEISURE_LABEL.containsKey(kind) ? LEISURE_LABEL.get(kind)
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
                    detail, address, distance, d.path("place_url").asString(null), phone.isBlank() ? null : phone));
        }
        return out;
    }

    /**
     * 상권 지표와 같은 기준으로 분류한다 (pipeline/places/station_metrics.py): 음식점에서 술집·카페·간식(빵·디저트)·
     * 구내식당 제외, 주점은 술집만, 카페는 카페만. 카테고리 검색에도 여가시설 등이 섞여 들어와 직접 거른다.
     */
    private static final java.util.Map<Visit, String> LEISURE_LABEL = java.util.Map.of(
            Visit.KARAOKE, "노래방", Visit.STUDY, "스터디카페", Visit.BILLIARDS, "당구장", Visit.BOWLING, "볼링장",
            Visit.BOARDGAME, "보드게임카페", Visit.ESCAPE, "방탈출");

    private static String keyword(String query, String common) {
        return "/v2/local/search/keyword.json?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8) + common;
    }

    static boolean fits(Visit kind, String categoryName) {
        switch (kind) {   // 여가 (D-58): 카카오 분류 이름으로 확인 (예: "가정,생활 > 여가시설 > 노래방")
            case KARAOKE -> {
                return categoryName.contains("노래방");
            }
            case STUDY -> {
                return categoryName.contains("스터디카페") || categoryName.contains("독서실");
            }
            case BILLIARDS -> {
                return categoryName.contains("당구");
            }
            case BOWLING -> {
                return categoryName.contains("볼링");
            }
            case BOARDGAME -> {
                return categoryName.contains("보드카페") || categoryName.contains("보드게임");
            }
            case ESCAPE -> {
                return categoryName.contains("방탈출");
            }
            default -> {
                // 아래 음식 3종
            }
        }
        if (!categoryName.startsWith("음식점")) {
            return false;
        }
        boolean bar = categoryName.contains("술집");
        boolean cafe = categoryName.contains("카페");
        return switch (kind) {
            case BAR -> bar;
            case CAFE -> cafe;
            case RESTAURANT -> !bar && !cafe && !categoryName.contains("간식") && !categoryName.contains("구내식당");
            default -> false;
        };
    }
}
