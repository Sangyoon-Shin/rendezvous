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
        return call(path, body -> parse(kind, body), List.of());
    }

    /** 검색어 검색 (D-40): 업종을 거르지 않고, 분류는 카카오 분류의 마지막 단계(예: 노래방, 육류,고기)로 보여 준다. */
    @Override
    public List<Place> searchKeyword(String query, double lat, double lon, int radiusMeters) {
        return searchKeyword(query, lat, lon, radiusMeters, 1).places();
    }

    @Override
    public PlacePage searchKeyword(String query, double lat, double lon, int radiusMeters, int page) {
        PlacePage none = new PlacePage(List.of(), false);
        if (!http.configured() || query == null || query.isBlank()) {
            return none;
        }
        String path = "/v2/local/search/keyword.json?query=" + URLEncoder.encode(query.trim(), StandardCharsets.UTF_8)
                + "&x=" + lon + "&y=" + lat + "&radius=" + radiusMeters + "&sort=accuracy&size=15&page=" + page;
        String q = query.trim();
        return call(path, body -> new PlacePage(parseKeyword(q, body), !body.path("meta").path("is_end").asBoolean(true)), none);
    }

    private <T> T call(String path, java.util.function.Function<JsonNode, T> parser, T fallback) {
        try {
            KakaoHttp.Response r = http.get(path);
            if (r.status() >= 400 || r.body() == null) {
                log.warn("Kakao place search failed: HTTP {}", r.status());
                return fallback;
            }
            return parser.apply(r.body());
        } catch (KakaoHttp.KakaoCallException e) {
            log.warn("Kakao place search failed: {}", e.getMessage());
            return fallback;
        }
    }

    static List<Place> parse(Visit kind, JsonNode body) {
        return parse(kind, body, categoryName -> fits(kind, categoryName), false);
    }

    static List<Place> parseKeyword(JsonNode body) {
        return parse(null, body, categoryName -> true, true);
    }

    /** 검색어 결과에서 모임 장소가 아닌 곳을 뺀다 (D-46). */
    static List<Place> parseKeyword(String query, JsonNode body) {
        List<Place> out = new ArrayList<>();
        java.util.Map<String, JsonNode> docs = new java.util.HashMap<>();
        for (JsonNode d : body.path("documents")) {
            docs.put("kakao:" + d.path("id").asString(""), d);
        }
        for (Place p : parse(null, body, categoryName -> true, true)) {
            JsonNode d = docs.get(p.id());
            if (d != null && meetingPlace(query, d.path("place_name").asString(""), d.path("category_name").asString(""))) {
                out.add(p);
            }
        }
        return out;
    }

    /** 모임으로 가지 않는 업종 (분류 첫 단계). 분류 이름에 검색어가 들어 있으면 예외 (예: 스터디카페). */
    private static final java.util.Set<String> NOT_MEETING_TOP = java.util.Set.of(
            "서비스,산업", "부동산", "금융,보험", "사회,공공기관", "의료,건강", "교통,수송", "교육,학문", "산업");
    /** 가정,생활 아래에서 모임 장소로 보는 분류 (나머지는 꽃집·편의점·화장실·패션 등 생활 업종) */
    private static final java.util.Set<String> LIFE_LEISURE = java.util.Set.of("여가시설", "취미", "백화점");
    /** 문화·예술이어도 모임 장소가 아닌 곳 (분류 어느 단계든) */
    private static final java.util.Set<String> NOT_MEETING_PART = java.util.Set.of("출판사", "종교");
    /** 이름 자체가 장소인 분류: 이름에만 검색어가 있어도 맞다 (예: 여의도한강공원, 탑골공원) */
    private static final java.util.Set<String> DESTINATION_TOP = java.util.Set.of("여행", "문화,예술");

    /**
     * 검색어 결과가 모임 장소인지 (D-46). 카카오 키워드 검색은 이름에 검색어가 든 곳도 돌려줘서 "한강" → 한강코팅(인쇄),
     * 한강빌딩(부동산), 한강반점(중식)이 나온다.
     * <ol>
     *   <li>분류 이름에 검색어가 있으면 맞다 (노래방 → "여가시설 > 노래방").</li>
     *   <li>생활·산업·공공 업종이면 뺀다.</li>
     *   <li>이름에만 검색어가 있으면(분류로는 안 맞음) 공원·관광지·문화시설·여가시설·스포츠 시설일 때만 맞다.
     *       음식점 이름에만 든 경우(한강반점, 영화관옆 호프집)는 뺀다. 이름에 없으면 카카오가 메뉴·태그로 찾은 것이라 둔다
     *       (삼겹살 → 시민식당).</li>
     * </ol>
     */
    static boolean meetingPlace(String query, String placeName, String categoryName) {
        String q = squash(query);
        if (q.isEmpty()) {
            return true;
        }
        String[] parts = categoryName.split(">");
        String top = parts[0].trim();
        String second = parts.length > 1 ? parts[1].trim() : "";
        boolean notMeetingPart = java.util.Arrays.stream(parts).map(String::trim).anyMatch(NOT_MEETING_PART::contains);
        if (squash(categoryName).contains(q)) {
            return true;
        }
        boolean leisure = (DESTINATION_TOP.contains(top) && !notMeetingPart)
                || (top.equals("가정,생활") && LIFE_LEISURE.contains(second))
                || (top.equals("스포츠,레저") && !second.equals("스포츠용품"));
        if (NOT_MEETING_TOP.contains(top) || notMeetingPart || (top.equals("가정,생활") && !leisure)
                || (top.equals("여행") && second.equals("공원시설물"))) {
            return false;
        }
        if (squash(placeName).contains(q)) {
            return leisure;
        }
        return true;
    }

    private static String squash(String s) {
        return s == null ? "" : s.replaceAll("[\s,·]", "").toLowerCase(java.util.Locale.ROOT);
    }

    private static List<Place> parse(Visit kind, JsonNode body, java.util.function.Predicate<String> accept, boolean lastCategory) {
        List<Place> out = new ArrayList<>();
        for (JsonNode d : body.path("documents")) {
            String categoryName = d.path("category_name").asString("");
            if (!accept.test(categoryName)) {
                continue;
            }
            String[] parts = categoryName.split(">");
            // 여가 업소는 카카오 2단계 분류("여가시설", "전문대행")가 막연해 종류 이름으로 보여 준다 (D-58)
            String category = kind != null && LEISURE_LABEL.containsKey(kind) ? LEISURE_LABEL.get(kind)
                    : lastCategory ? parts[parts.length - 1].trim()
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
