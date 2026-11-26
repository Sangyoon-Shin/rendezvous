package com.example.meetpoint.location;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 검색어 결과에서 이름만 같은 가게를 빼는지 (D-46). 분류는 2026-11-26 카카오 실제 응답에서 가져왔다. */
class KakaoKeywordFilterTest {

    private static boolean ok(String q, String name, String category) {
        return KakaoPlaceSearchClient.meetingPlace(q, name, category);
    }

    @Test
    void hanRiverKeepsParksAndDropsShopsNamedAfterIt() {
        assertThat(ok("한강", "여의도한강공원", "여행 > 공원")).isTrue();
        assertThat(ok("한강", "한강코팅", "서비스,산업 > 인쇄,복사")).isFalse();
        assertThat(ok("한강", "한강빌딩", "부동산 > 빌딩")).isFalse();
        assertThat(ok("한강", "한강화원", "가정,생활 > 꽃집,꽃배달")).isFalse();
        assertThat(ok("한강", "삼성생명 한강지점", "금융,보험 > 보험 > 삼성생명")).isFalse();
        assertThat(ok("한강", "한강반점", "음식점 > 중식 > 중국요리")).isFalse();
        assertThat(ok("한강", "한강공원여의도나들목 진출입로2", "교통,수송 > 입출구")).isFalse();
        assertThat(ok("한강", "여의도한강공원 멀티플라자", "여행 > 공원시설물")).isFalse();
        assertThat(ok("한강", "한강노래터", "가정,생활 > 유흥시설 > 유흥주점")).isFalse();
        assertThat(ok("한강", "도서출판 한강", "문화,예술 > 도서 > 출판사")).isFalse();
        assertThat(ok("한강", "한강수상법당", "문화,예술 > 종교 > 불교")).isFalse();
        assertThat(ok("한강", "한강우성아파트", "부동산 > 주거시설 > 아파트")).isFalse();
        assertThat(ok("한강", "뚝섬한강공원", "여행 > 공원 > 도시근린공원")).isTrue();
        assertThat(ok("한강", "뚝섬 한강공원 수영장", "스포츠,레저 > 수영,수상 > 수영장")).isTrue();
        assertThat(ok("한강", "뚝섬한강공원 제3주차장", "교통,수송 > 교통시설 > 주차장 > 공영주차장")).isFalse();
        assertThat(ok("노래방", "음치노래방", "가정,생활 > 유흥시설 > 노래방")).isTrue();
    }

    @Test
    void keepsWhatTheCategorySaysOrKakaoMatchedByMenu() {
        assertThat(ok("노래방", "OK노래연습장", "가정,생활 > 여가시설 > 노래방")).isTrue();
        assertThat(ok("삼겹살", "시민식당 본점", "음식점 > 한식 > 육류,고기")).isTrue();
        assertThat(ok("삼겹살", "하남돼지집 삼겹살", "음식점 > 한식 > 육류,고기 > 삼겹살")).isTrue();
        assertThat(ok("스터디카페", "피앤티스퀘어", "서비스,산업 > 전문대행 > 스터디카페")).isTrue();
        assertThat(ok("영화관", "CGV 피카디리1958", "문화,예술 > 영화,영상 > 영화관 > CGV")).isTrue();
        assertThat(ok("볼링장", "코끼리볼링장", "스포츠,레저 > 볼링")).isTrue();
        assertThat(ok("공원", "탑골공원", "여행 > 공원")).isTrue();
    }

    @Test
    void dropsFoodOrShopsThatOnlyShareTheName() {
        assertThat(ok("영화관", "영화관옆 호프집", "음식점 > 술집 > 호프,요리주점")).isFalse();
        assertThat(ok("미술관", "미술관옆돈까스 성수점", "음식점 > 일식 > 돈까스,우동")).isFalse();
        assertThat(ok("백화점", "종로3가 귀금속도매백화점", "가정,생활 > 패션 > 귀금속")).isFalse();
        assertThat(ok("백화점", "어메이징크리 현대백화점 더현대서울", "스포츠,레저 > 스포츠용품")).isFalse();
        assertThat(ok("백화점", "AK플라자 홍대", "가정,생활 > 백화점")).isTrue();
        assertThat(ok("산책", "마음산책 심리상담센터", "의료,건강 > 상담")).isFalse();
    }

    @Test
    void parseKeywordAppliesTheFilter() throws Exception {
        var body = JsonMapper.builder().build().readTree("""
                {"documents":[
                  {"id":"1","place_name":"여의도한강공원","category_name":"여행 > 공원","distance":"300","x":"126.93","y":"37.52"},
                  {"id":"2","place_name":"한강코팅","category_name":"서비스,산업 > 인쇄,복사","distance":"100"}]}""");
        assertThat(KakaoPlaceSearchClient.parseKeyword("한강", body)).extracting(PlaceSearchClient.Place::name)
                .containsExactly("여의도한강공원");
    }
}
