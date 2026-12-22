package com.example.meetpoint.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.meetpoint.area.StationData;
import com.example.meetpoint.location.PlaceSearchClient;
import com.example.meetpoint.location.PlaceSearchClient.Place;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.CustomPurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.recommendation.dto.RecommendationResult;
import com.example.meetpoint.recommendation.dto.RecommendationResult.Card;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** 직접 입력 목적 (D-40): 테마 가게가 있는 역만, 테마 백분위를 순위에 반영, 검색어 가게를 방문 후보 앞에. */
class CustomPurposeRecommendationTest {

    private final RecommendationProperties props = new RecommendationProperties("서울", "kakao", 40, 4);
    private final AtomicInteger keywordCalls = new AtomicInteger();

    /** 기본 가짜 검색 + 검색어 검색은 "고기집" 2곳 */
    private final PlaceSearchClient places = new PlaceSearchClient() {
        @Override
        public List<Place> search(com.example.meetpoint.purpose.Subpurpose.Visit kind, double lat, double lon,
                                  int radius) {
            return Fixtures.places().search(kind, lat, lon, radius);
        }

        @Override
        public List<Place> searchKeyword(String query, double lat, double lon, int radius) {
            keywordCalls.incrementAndGet();
            int s = Fixtures.index(lon);
            return List.of(new Place("kakao:kw" + s + "-0", query + "집A", "육류,고기", "육류,고기", "서울", 120, null),
                    new Place("kakao:kw" + s + "-1", query + "집B", "육류,고기", "육류,고기", "서울", 200, null));
        }
    };
    private final PrototypeRecommendationService service =
            new PrototypeRecommendationService(null, null, places, props);

    private static Participant p(String name, String origin) {
        return new Participant(name, origin, 60, null, null);
    }

    /** 8개 역, 상권은 S6 이 가장 크지만 고깃집은 S2·S5 에만 있고 S5 가 백분위가 높다. */
    private static StationData city() {
        double[] restaurants = {50, 80, 120, 200, 210, 300, 900, 60};
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < restaurants.length; i++) {
            Map<String, Double> x = new HashMap<>(Fixtures.metrics(restaurants[i], 15, 12, 10, 4, 15));
            x.put("theme_meat_500m", i == 2 ? 3.0 : i == 5 ? 40.0 : 0.0);
            x.put("theme_meat_pct", i == 2 ? 40.0 : i == 5 ? 95.0 : 10.0);
            m.add(x);
        }
        return Fixtures.city(m);
    }

    private RecommendationResult run(CustomPurpose custom) {
        var request = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL, List.of(p("가", "S0"), p("나", "S7")),
                custom);
        return service.recommend(request, city(), null);
    }

    @Test
    void themeLimitsCandidatesToStationsWithThatKindOfStore() {
        RecommendationResult r = run(new CustomPurpose("meat", "삼겹살", "DICTIONARY"));
        List<Card> all = new ArrayList<>(r.recommendations());
        all.addAll(r.nearbyRecommendations());
        assertThat(all).isNotEmpty();
        assertThat(all).extracting(Card::candidateAreaId).allMatch(id -> id.equals("S2") || id.equals("S5"));
        assertThat(r.recommendations().getFirst().candidateAreaId()).isEqualTo("S5");
        assertThat(r.recommendations().getFirst().metrics()).extracting(RecommendationResult.Metric::label)
                .contains("반경 500m 고깃집");
    }

    @Test
    void keywordPlacesComeFirstAndResultExplainsInterpretation() {
        RecommendationResult r = run(new CustomPurpose("meat", "삼겹살", "DICTIONARY"));
        Card first = r.recommendations().getFirst();
        assertThat(first.visitCandidates().get(0).name()).isEqualTo("삼겹살집A");
        assertThat(first.visitCandidates().get(1).name()).isEqualTo("삼겹살집B");
        assertThat(r.customPurpose().themeLabel()).isEqualTo("고깃집");
        assertThat(r.customPurpose().storeBasis()).isTrue();
        assertThat(r.customPurpose().message()).contains("고깃집").contains("식사");
        // 후보마다 한 번만 (두 보기에 겹쳐도)
        int cards = (int) java.util.stream.Stream.concat(r.recommendations().stream(),
                r.nearbyRecommendations().stream()).map(Card::candidateAreaId).distinct().count();
        assertThat(keywordCalls.get()).isEqualTo(cards);
    }

    @Test
    void unknownThemeCodeIsIgnoredAndNoCustomMeansNoKeywordSearch() {
        RecommendationResult unknown = run(new CustomPurpose("nothing", null, "LLM"));
        assertThat(unknown.customPurpose().themeCode()).isNull();
        assertThat(unknown.recommendations()).isNotEmpty();
        RecommendationResult plain = service.recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(p("가", "S0"), p("나", "S7"))), city(), null);
        assertThat(plain.customPurpose()).isNull();
        assertThat(keywordCalls.get()).isZero();
    }

    @Test
    void cardWithoutKeywordPlacesGetsNotice() {
        var noKeyword = new PrototypeRecommendationService(null, null, Fixtures.places(), props);   // 검색어 검색은 빈 목록
        var request = new PrototypeRecommendationRequest(Subpurpose.SOCIAL_GENERAL, List.of(p("가", "S0"), p("나", "S7")),
                new CustomPurpose("activity", "방탈출", "LLM"));
        RecommendationResult r = noKeyword.recommend(request, city(), null);
        var misses = r.warnings().stream().filter(w -> w.code().equals("KEYWORD_PLACE_NOT_FOUND")).toList();
        assertThat(misses).isNotEmpty();
        assertThat(misses).extracting(RecommendationResult.Warning::candidateAreaId).doesNotHaveDuplicates();
        assertThat(misses.getFirst().message()).contains("'방탈출' 가게를 근처에서 찾지 못해");
        assertThat(r.recommendations().getFirst().visitCandidates()).isNotEmpty();   // 다른 가게는 보여 준다
    }

    @Test
    void storeBasisFalseThemeSearchesOnlyWithoutFiltering() {
        RecommendationResult r = run(new CustomPurpose("activity", "방탈출", "DICTIONARY"));
        assertThat(r.recommendations()).extracting(Card::candidateAreaId).contains("S6");
        assertThat(r.customPurpose().storeBasis()).isFalse();
        assertThat(r.recommendations().getFirst().visitCandidates().getFirst().name()).isEqualTo("방탈출집A");
    }

    // ---------------------------------------------------------- 모임 목적과 맞는 정도 (D-41)

    @Test
    void cardExplainsHowWellItFitsThePurpose() {
        RecommendationResult r = run(new CustomPurpose("meat", "삼겹살", "DICTIONARY"));
        var fit = r.recommendations().getFirst().purposeFit();
        assertThat(fit).isNotNull();
        assertThat(fit.headline()).startsWith("고깃집 식사 모임");
        assertThat(fit.level()).isIn("GOOD", "OK");
        assertThat(fit.reasons()).containsExactly("근처에 '삼겹살' 가게 2곳",
                "반경 500m 고깃집 40곳 (수도권 역 중 상위 5%)", "반경 500m 음식점 300곳");
        assertThat(fit.topPercent()).isBetween(1, 100);
    }

    @Test
    void plainPurposeCardExplainsWithPurposeMetrics() {
        RecommendationResult r = service.recommend(new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,
                List.of(p("가", "S0"), p("나", "S7"))), city(), null);
        var fit = r.recommendations().getFirst().purposeFit();
        assertThat(fit.headline()).startsWith("식사 모임에");
        assertThat(fit.reasons()).hasSize(2);
        assertThat(fit.reasons().getFirst()).startsWith("반경 500m 음식점 ");
        assertThat(fit.reasons().get(1)).startsWith("상권 활성도 수도권 역 중 상위 ");
        assertThat(r.nearbyRecommendations()).allSatisfy(c -> assertThat(c.purposeFit()).isNotNull());
    }

    @Test
    void missingKeywordPlacesLowersTheFit() {
        var noKeyword = new PrototypeRecommendationService(null, null, Fixtures.places(), props);
        var request = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL, List.of(p("가", "S0"), p("나", "S7")),
                new CustomPurpose("activity", "방탈출", "LLM"));
        var fit = noKeyword.recommend(request, city(), null).recommendations().getFirst().purposeFit();
        assertThat(fit.level()).isIn("OK", "WEAK");
        assertThat(fit.reasons().getFirst()).isEqualTo("근처에서 '방탈출' 가게는 찾지 못했어요");
    }

    @Test
    void keywordOnlyPurposeIsWeakWhenThePlaceIsMissing() {
        var noKeyword = new PrototypeRecommendationService(null, null, Fixtures.places(), props);
        var request = new PrototypeRecommendationRequest(Subpurpose.SOCIAL_GENERAL, List.of(p("가", "S0"), p("나", "S7")),
                new CustomPurpose(null, "한강", "LLM"));
        var cards = noKeyword.recommend(request, city(), null).recommendations();
        assertThat(cards).isNotEmpty().allSatisfy(c -> assertThat(c.purposeFit().level()).isEqualTo("WEAK"));
    }

    @Test
    void quietThemeExplainsTheShareOfBarsAndKaraoke() {
        double[] restaurants = {50, 80, 120, 200, 210, 300, 900, 60};
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < restaurants.length; i++) {
            Map<String, Double> x = new HashMap<>(Fixtures.metrics(restaurants[i], 15, 12, 10, 4, 15));
            x.put("theme_date_500m", 200.0);
            x.put("theme_date_pct", 10.0 * i + 5);
            x.put("theme_date_noisy_pct", 19.0);
            m.add(x);
        }
        var request = new PrototypeRecommendationRequest(Subpurpose.CAFE_TALK, List.of(p("가", "S0"), p("나", "S7")),
                new CustomPurpose("date", "소개팅", "DICTIONARY"));
        Card card = service.recommend(request, Fixtures.city(m), null).recommendations().getFirst();
        assertThat(card.purposeFit().reasons()).hasSize(3);
        assertThat(card.purposeFit().reasons().get(1)).isEqualTo("반경 500m 카페, 양식, 디저트 200곳");
        assertThat(card.purposeFit().reasons().get(2))
                .startsWith("술집, 노래방, PC방 비율 19% (조용한 편), 조용함은 수도권 역 중 상위 ");
        assertThat(card.metrics()).anySatisfy(x -> assertThat(x.code()).isEqualTo("facility.share.noisy.date"));
    }

    @Test
    void groupThemeExplainsLargeRestaurants() {
        double[] restaurants = {50, 80, 120, 200, 210, 300, 900, 60};
        List<Map<String, Double>> m = new ArrayList<>();
        for (int i = 0; i < restaurants.length; i++) {
            Map<String, Double> x = new HashMap<>(Fixtures.metrics(restaurants[i], 15, 12, 10, 4, 15));
            x.put("theme_group_500m", 30.0);
            x.put("theme_group_pct", 10.0 * i + 5);
            x.put("group_large_share", 28.0);
            m.add(x);
        }
        var request = new PrototypeRecommendationRequest(Subpurpose.DRINKING_GENERAL,
                List.of(p("가", "S0"), p("나", "S7")), new CustomPurpose("group", "회식", "DICTIONARY"));
        var reasons = service.recommend(request, Fixtures.city(m), null).recommendations().getFirst()
                .purposeFit().reasons();
        assertThat(reasons).hasSize(3);
        assertThat(reasons.get(1)).startsWith("반경 500m 100㎡ 이상 넓은 식당, 주점 30곳 (수도권 역 중 상위 ");
        assertThat(reasons.get(2)).isEqualTo("주변 식당, 주점 중 넓은 곳(100㎡ 이상) 28%");
    }

    @Test
    void noisyShareWords() {
        assertThat(PurposeFitExplainer.noisyText(19)).isEqualTo("술집, 노래방, PC방 비율 19% (조용한 편)");
        assertThat(PurposeFitExplainer.noisyText(38)).endsWith("(보통)");
        assertThat(PurposeFitExplainer.noisyText(50)).endsWith("(술집이 많은 편)");
    }

    @Test
    void ranksGiveTopPercent() {
        var ranks = new PurposeFitExplainer.Ranks(new double[] {10, 20, 30, 40, 50, 60, 70, 80, 90, 100});
        assertThat(ranks.topPercent(100)).isEqualTo(10);
        assertThat(ranks.topPercent(95)).isEqualTo(20);
        assertThat(ranks.topPercent(50)).isEqualTo(60);
        assertThat(ranks.topPercent(5)).isEqualTo(100);
        assertThat(new PurposeFitExplainer.Ranks(new double[0]).topPercent(50)).isNull();
    }
}
