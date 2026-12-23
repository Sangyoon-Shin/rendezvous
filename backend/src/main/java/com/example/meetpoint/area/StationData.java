package com.example.meetpoint.area;

import com.example.meetpoint.transit.graph.BusNetwork;
import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 추천에 쓰는 오프라인 데이터 묶음: 지하철 그래프 + 역별 상권 지표.
 *
 * @param areas           역 묶음 id → 역 (그래프의 모든 역 묶음. 지표는 범위 안 역에만 있음)
 * @param region          추천 범위: 역 주소 앞부분 목록, 쉼표 구분 (예: "서울,경기,인천", D-34)
 * @param dataAsOf        상가정보 기준 연월
 * @param analysisVersion 지표 계산 버전
 * @param profiles        역 묶음 id → 카드에 붙일 상권 특징 (D-39). 연결된 상권이 없는 역은 없음
 * @param bus             버스 노선망 (D-110). 적재하지 않았으면 빈 노선망이고 예상 시간은 지하철만으로 계산
 */
public record StationData(SubwayGraph graph, Map<String, StationArea> areas, String region, String dataAsOf,
                          String analysisVersion, Map<String, DistrictProfile> profiles, BusNetwork bus) {

    /** 버스 노선망이 없는 형식. */
    public StationData(SubwayGraph graph, Map<String, StationArea> areas, String region, String dataAsOf,
                       String analysisVersion, Map<String, DistrictProfile> profiles) {
        this(graph, areas, region, dataAsOf, analysisVersion, profiles, BusNetwork.EMPTY);
    }

    /** 상권 특징이 없는 형식. */
    public StationData(SubwayGraph graph, Map<String, StationArea> areas, String region, String dataAsOf,
                       String analysisVersion) {
        this(graph, areas, region, dataAsOf, analysisVersion, Map.of());
    }

    /** 그 역(도착점)의 상권 특징. 없으면 null. */
    public DistrictProfile profile(String areaId) {
        return profiles == null ? null : profiles.get(areaId);
    }

    public Collection<StationArea> all() {
        return areas.values();
    }

    public StationArea area(String id) {
        return areas.get(id);
    }

    /** 범위 지역 이름들 ("서울", "경기", "인천"). */
    public List<String> regions() {
        return Arrays.stream(region.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    /** 화면·오류 문구용 ("서울·경기·인천"). */
    public String regionLabel() {
        return String.join(", ", regions());
    }

    public boolean inRegion(StationArea a) {
        return inRegionAddress(a.address());
    }

    /**
     * 주소가 범위 지역으로 시작하는지. 역 주소("서울특별시 …", "경기도 …")와 카카오 주소("서울 …", "인천 …") 모두
     * 시·도가 맨 앞이다. 앞부분만 보므로 "○○경기장" 같은 장소 이름에는 걸리지 않는다.
     */
    public boolean inRegionAddress(String address) {
        if (address == null) {
            return false;
        }
        String a = address.strip();
        return regions().stream().anyMatch(a::startsWith);
    }
}
