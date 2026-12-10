package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.recommendation.RecommendationRules.Passed;
import com.example.meetpoint.recommendation.dto.RecommendationResult.ArrivalPoint;
import com.example.meetpoint.recommendation.dto.RecommendationResult.WalkCourse;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** 공개 안내도로 확인한 코스. 역 ID는 추정 교통과 기존 투표·기록을 연결하는 데 쓴다. */
public final class WalkCourses {
    public static final String EVIDENCE_CODE = "WALK_COURSE";
    private static final int MAX_EXTRA_TRAVEL_MINUTES = 15;
    private static final Map<String, Entry> ENTRIES = Map.of(
            "G0212", new Entry(37.51764, 127.11323, new WalkCourse(
                    "올림픽공원 호반의 길", "올림픽공원 세계평화의 문 앞", 1302, 20, "LOOP", true,
                    "https://www.ksponco.or.kr/menu.es?mid=a20202000000")),
            "G0525", new Entry(37.51195, 127.10430, new WalkCourse(
                    "석촌호수 둘레길", "석촌호수 송파관광정보센터 앞", 2500, 40, "LOOP", true,
                    "https://www.songpa.go.kr/culture/detailInfo.do?key=3822&rcpp=6&resrceCd=TR0147-1000053&sc1=TR0147")),
            "G0050", new Entry(37.51144, 126.99781, new WalkCourse(
                    "반포한강공원 한강 남단 코스", "반포한강공원 달빛광장", 2800, 45, "OUT_AND_BACK", true,
                    "https://culture.seoul.go.kr/culture/cmmn/file/fileDown.do?atchFileId=cbbfa216222b4a64ab63ecdf49266d92&bbsId=&fileSn=2&menuNo=200051")),
            "G0334", new Entry(37.39377, 126.63023, new WalkCourse(
                    "송도 센트럴파크 수변 산책로", "송도 센트럴파크 웨스트보트하우스 앞", null, null, "ONE_WAY", null,
                    "https://www.yeonsu.go.kr/UpFiles/board_327/%EB%B9%9B%EC%9D%B4_%EC%95%84%EB%A6%84%EB%8B%A4%EC%9A%B4_%EA%B5%AD%EC%A0%9C%EB%8F%84%EC%8B%9C_%EC%9D%B8%EC%B2%9C%EB%A7%8C%EB%93%A4%EA%B8%B0.pdf#page=187")));

    private WalkCourses() {
    }

    record Entry(double lat, double lng, WalkCourse course) {
        StationArea destination(StationArea station) {
            return new StationArea(station.id(), course.name(), station.lines(), station.lat(), station.lon(),
                    station.address(), station.metrics(), lat, lng,
                    Origins.walkMinutes(StationArea.distanceMeters(station.lat(), station.lon(), lat, lng)));
        }
    }

    static Entry entry(String stationId) {
        return ENTRIES.get(stationId);
    }

    public static String meetingPoint(String stationId, String defaultName) {
        Entry entry = entry(stationId);
        return entry == null ? defaultName : entry.course().meetingPoint();
    }

    public static ArrivalPoint confirmedArrival(
            String stationId, String name) {
        Entry entry = entry(stationId);
        if (entry == null || !entry.course().meetingPoint().equals(name)) {
            return null;
        }
        return new ArrivalPoint(
                entry.lat(), entry.lng(), "WALK_COURSE", false, null, entry.course());
    }

    static double score(WalkCourse course) {
        Integer minutes = course.minutes();
        int length = minutes == null ? 0 : Math.max(0, 35 - Math.max(0, Math.max(30 - minutes, minutes - 60)));
        int continuity = Boolean.TRUE.equals(course.connectedPath()) ? 25 : 0;
        int returnability = switch (course.shape()) {
            case "LOOP" -> 20;
            case "OUT_AND_BACK" -> 12;
            default -> 0;
        };
        // 분위기 선호를 아직 받지 않아 나머지 80점을 100점으로 환산한다.
        return (length + continuity + returnability) * 100.0 / 80;
    }

    static <T> List<Passed<T>> rank(List<Passed<T>> passed) {
        int fastest = passed.stream().mapToInt(Passed::maxMinutes).min().orElse(0);
        return passed.stream()
                .filter(p -> p.maxMinutes() <= fastest + MAX_EXTRA_TRAVEL_MINUTES)
                .sorted(Comparator.<Passed<T>>comparingDouble(Passed::rank).reversed()
                        .thenComparingInt(Passed::maxMinutes).thenComparing(p -> p.area().id()))
                .limit(3)
                .toList();
    }
}
