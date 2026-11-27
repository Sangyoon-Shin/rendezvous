package com.example.meetpoint.area;

import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.Collection;
import java.util.Map;

/**
 * 추천에 쓰는 오프라인 데이터 묶음: 지하철 그래프 + 역별 상권 지표.
 *
 * @param areas           역 묶음 id → 역 (그래프의 모든 역 묶음. 지표는 테스트 범위 역에만 있음)
 * @param region          추천 범위: 역 주소 앞부분(시·도) 목록, 쉼표 구분 (D-55)
 * @param dataAsOf        상가정보 기준 연월
 * @param analysisVersion 지표 계산 버전
 */
public record StationData(SubwayGraph graph, Map<String, StationArea> areas, String region, String dataAsOf,
                          String analysisVersion) {

    public Collection<StationArea> all() {
        return areas.values();
    }

    public StationArea area(String id) {
        return areas.get(id);
    }

    /** 범위의 시·도 이름들. region 은 쉼표로 구분 (예: "서울,경기,인천", D-55). */
    public java.util.List<String> regions() {
        return java.util.Arrays.stream(region.split(",")).map(String::strip).filter(r -> !r.isEmpty()).toList();
    }

    /** 화면 안내용 범위 이름 (예: "서울·경기·인천"). */
    public String regionLabel() {
        return String.join("·", regions());
    }

    public boolean inRegion(StationArea a) {
        return a.address() != null && regions().stream().anyMatch(a.address()::startsWith);
    }

    /** 카카오 장소·주소 검색 결과의 주소가 범위 안인지 ("서울 ...", "경기 성남시 ...", "인천광역시 ..."). */
    public boolean addressInRegion(String address) {
        return address != null && regions().stream().anyMatch(address::contains);
    }
}
