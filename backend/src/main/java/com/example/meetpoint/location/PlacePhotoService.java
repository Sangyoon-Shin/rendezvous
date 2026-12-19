package com.example.meetpoint.location;

import com.example.meetpoint.common.kakao.KakaoHttp;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 가게 사진 (12-19 개편, 상윤: 장소 목록에 가게 사진). 카카오(다음) 이미지 검색으로 "가게 이름 + 구 · 동" 을 찾아
 * 첫 결과의 미리보기(thumbnail_url, https)와 출처 글 주소를 돌려준다. 요청 때만 조회하고 저장 · 로그하지 않는다 (명세서 17.4).
 * 못 찾거나 한도 · 오류면 빈 응답(url null) — 화면은 가게 종류 그림을 보여 준다.
 */
@Service
public class PlacePhotoService {

    private static final Logger log = LoggerFactory.getLogger(PlacePhotoService.class);

    /** @param url 미리보기 이미지 (없으면 null) · @param source 이미지가 실린 글 (출처 표시용) */
    public record PlacePhoto(String url, String source) {
        static final PlacePhoto NONE = new PlacePhoto(null, null);
    }

    private final KakaoHttp kakao;

    public PlacePhotoService(KakaoHttp kakao) {
        this.kakao = kakao;
    }

    public PlacePhoto find(String name, String address) {
        String clean = name == null ? "" : name.strip();
        if (clean.isEmpty() || !kakao.configured()) {
            return PlacePhoto.NONE;
        }
        String query = (clean + " " + area(address)).strip();
        try {
            KakaoHttp.Response r = kakao.get("/v2/search/image?size=3&sort=accuracy&query="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8));
            if (r.status() != 200 || r.body() == null) {
                return PlacePhoto.NONE;
            }
            for (JsonNode doc : r.body().path("documents")) {
                String thumb = doc.path("thumbnail_url").asString("");
                if (thumb.startsWith("https://")) {
                    return new PlacePhoto(thumb, doc.path("doc_url").asString(null));
                }
            }
            return PlacePhoto.NONE;
        } catch (KakaoHttp.KakaoCallException e) {
            log.debug("가게 사진 조회 실패: {}", e.getClass().getSimpleName());
            return PlacePhoto.NONE;
        }
    }

    /** "서울 종로구 종로 19" → "종로구 종로" (구 · 동 정도만 붙여 같은 이름 다른 가게를 줄인다) */
    static String area(String address) {
        if (address == null || address.isBlank()) {
            return "";
        }
        return Arrays.stream(address.strip().split("\\s+")).skip(1).limit(2).collect(Collectors.joining(" "));
    }
}
