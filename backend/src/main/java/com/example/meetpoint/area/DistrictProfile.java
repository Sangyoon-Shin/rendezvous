package com.example.meetpoint.area;

import java.util.List;

/**
 * 추천 카드에 붙이는 상권 특징 (D-39). 상가 밀집으로 찾은 상권을 역의 도착점에 연결한 것으로,
 * 공공 상가 데이터에서 규칙으로 만든 문장이다 (station_district_profile, pipeline/places/districts.py).
 *
 * @param name        상권 이름 (예: "부평역 일대"). 카드의 역 이름과 다를 수 있다
 * @param description 강점 → 잘 맞는 목적 → 아쉬운 점 한 문단
 * @param purposes    잘 맞는 목적 이름 (최대 2개, 예: 술자리, 카페·대화, 식사, 친목)
 */
public record DistrictProfile(String name, String description, List<String> purposes) {
}
