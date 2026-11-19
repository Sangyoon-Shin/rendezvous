package com.example.meetpoint.area;

import com.example.meetpoint.transit.graph.SubwayGraph;
import java.util.Collection;
import java.util.Map;

/**
 * 추천에 쓰는 오프라인 데이터 묶음: 지하철 그래프 + 역별 상권 지표.
 *
 * @param areas           역 묶음 id → 역 (그래프의 모든 역 묶음. 지표는 테스트 범위 역에만 있음)
 * @param region          테스트 범위 (역 주소 앞부분)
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

    public boolean inRegion(StationArea a) {
        return a.address() != null && a.address().startsWith(region);
    }
}
