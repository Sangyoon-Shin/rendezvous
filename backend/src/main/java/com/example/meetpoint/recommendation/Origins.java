package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.StationArea;
import com.example.meetpoint.area.StationData;
import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.transit.client.TransitRouteClient.Mode;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteLeg;
import com.example.meetpoint.transit.client.TransitRouteClient.RoutePoint;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import java.util.Comparator;
import java.util.List;

/**
 * 실제 출발 장소 처리 (명세서 3.4, 4.3, 8.1, 10.5, stage1-decisions D-25).
 *
 * <ul>
 *   <li>출발 좌표에서 도보 15분 안의 역을 최대 3개 잡아 그래프 추정의 출발점으로 쓴다 (8.1).</li>
 *   <li>도보 15분 안에 역이 없으면 가까운 역 3개까지 버스로 가는 것으로 근사한다 (8.1, 8.3):
 *       직선거리 × 1.4 ÷ 시속 18km + 대기 8분 [가설]. 걷는 편이 빠르면 걷기. 축소용 추정에만 쓴다 (실제 판정은 카카오 경로).</li>
 *   <li>도보 = 직선거리 × 1.3 ÷ 시속 4.5km [가설] (4.3).</li>
 *   <li>처음·마지막 도보는 카카오 응답의 첫 승차·마지막 하차 좌표로 추정하고, 도보 제한은 10.5 표로 판단한다.</li>
 * </ul>
 */
public final class Origins {

    public static final double WALK_M_PER_MIN = 75;
    public static final double WALK_FACTOR = 1.3;
    static final double ACCESS_WALK_MINUTES = 15;   // 명세서 8.1
    static final int MAX_ACCESS = 3;
    /**
     * 범위 확인: 가장 가까운 범위 안 역이 이보다 멀면 범위 밖으로 본다 [가설].
     * 수도권 외곽은 역 간격이 넓어 버스 근사 범위(5km)와 맞춘다 (D-34).
     */
    static final double REGION_MAX_METERS = 5000;
    /** 이 안이면 경로 API 없이 걸어가는 것으로 본다 [가설]. */
    static final double WALK_ONLY_MINUTES = 10;
    /** 경로가 없다고 나와도 이 안이면 걸어갈 수 있는 거리로 본다 [가설]. */
    static final double WALK_FALLBACK_MINUTES = 20;
    /** 추정 도보의 오차 여유 M (명세서 10.5). */
    static final double WALK_MARGIN_MINUTES = 2;
    /** 버스 근사 (명세서 8.3) [가설]: 직선거리 × 1.4 ÷ 시속 18km + 대기 8분 */
    static final double BUS_FACTOR = 1.4;
    static final double BUS_M_PER_MIN = 18_000 / 60.0;
    static final double BUS_WAIT_MINUTES = 8;
    /** 버스로 갈 역을 찾는 범위 [가설] */
    static final double BUS_ACCESS_MAX_METERS = 5_000;

    private Origins() {
    }

    public static double walkMinutes(double meters) {
        return meters * WALK_FACTOR / WALK_M_PER_MIN;
    }

    public static double busMinutes(double meters) {
        return meters * BUS_FACTOR / BUS_M_PER_MIN + BUS_WAIT_MINUTES;
    }

    public enum AccessMode { WALK, BUS }

    /** 출발 장소에서 역까지 (걷기 또는 버스 근사)의 추정 시간. */
    public record Access(StationArea station, double minutes, AccessMode mode) {
    }

    /**
     * @param near    공유용 표시 ("홍대입구역 근처")
     * @param access  도보 15분 안의 역 (가까운 순, 최대 3). 없으면 버스로 갈 가까운 역
     * @param nearLat 공유용 표시 역의 위도 (지도에 "○○역 근처"로 찍는 점 — 실제 출발 좌표가 아님, D-59)
     * @param nearLng 공유용 표시 역의 경도
     */
    public record Origin(double lat, double lng, String near, List<Access> access, double nearLat, double nearLng) {

        /** 걸어서 갈 역이 없어 버스 근사를 쓴 출발지. */
        public boolean busAccess() {
            return access.stream().anyMatch(a -> a.mode() == AccessMode.BUS);
        }

        Access accessTo(String stationId) {
            return access.stream().filter(a -> a.station().id().equals(stationId)).findFirst().orElse(null);
        }

        /** 출발지에서 후보의 도착점(상권 중심, D-36)까지 걷는 추정 시간. */
        double walkTo(StationArea candidate) {
            return walkMinutes(StationArea.distanceMeters(lat, lng, candidate.destLat(), candidate.destLon()));
        }
    }

    public static Origin resolve(Participant p, StationData data) {
        double lat;
        double lng;
        if (p.origin() != null) {
            lat = p.origin().lat();
            lng = p.origin().lng();
        } else if (p.originStationId() != null && !p.originStationId().isBlank()) {
            StationArea s = data.area(p.originStationId());
            if (s == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, p.nickname() + "님의 출발역을 찾을 수 없어요.");
            }
            lat = s.lat();
            lng = s.lon();
        } else {
            throw new BusinessException(ErrorCode.INVALID_INPUT, p.nickname() + "님의 출발지를 골라 주세요.");
        }
        return resolve(p.nickname(), lat, lng, data);
    }

    public static Origin resolve(String nickname, double lat, double lng, StationData data) {
        List<StationArea> byDistance = data.all().stream()
                .sorted(Comparator.comparingDouble((StationArea s) -> StationArea.distanceMeters(lat, lng, s.lat(), s.lon()))
                        .thenComparing(StationArea::id))
                .toList();
        StationArea nearestInRegion = byDistance.stream().filter(data::inRegion).findFirst().orElse(null);
        if (nearestInRegion == null
                || StationArea.distanceMeters(lat, lng, nearestInRegion.lat(), nearestInRegion.lon()) > REGION_MAX_METERS
                || !data.inRegion(byDistance.get(0))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    nickname + "님의 출발지가 추천 범위(" + data.regionLabel() + ") 밖이에요.");
        }
        List<Access> access = byDistance.stream()
                .map(s -> new Access(s, walkMinutes(StationArea.distanceMeters(lat, lng, s.lat(), s.lon())),
                        AccessMode.WALK))
                .filter(a -> a.minutes() <= ACCESS_WALK_MINUTES)
                .limit(MAX_ACCESS)
                .toList();
        if (access.isEmpty()) {
            // 걸어서 갈 역이 없다: 가까운 역 3개까지 버스로 (걷는 게 빠르면 걷기)
            access = byDistance.stream()
                    .filter(s -> StationArea.distanceMeters(lat, lng, s.lat(), s.lon()) <= BUS_ACCESS_MAX_METERS)
                    .limit(MAX_ACCESS)
                    .map(s -> {
                        double d = StationArea.distanceMeters(lat, lng, s.lat(), s.lon());
                        double walk = walkMinutes(d);
                        double bus = busMinutes(d);
                        return bus < walk ? new Access(s, bus, AccessMode.BUS) : new Access(s, walk, AccessMode.WALK);
                    })
                    .toList();
            if (access.isEmpty()) {
                StationArea s = byDistance.get(0);
                double d = StationArea.distanceMeters(lat, lng, s.lat(), s.lon());
                access = List.of(new Access(s, Math.min(walkMinutes(d), busMinutes(d)),
                        busMinutes(d) < walkMinutes(d) ? AccessMode.BUS : AccessMode.WALK));
            }
        }
        return new Origin(lat, lng, displayStation(nearestInRegion.name()) + " 근처", access,
                nearestInRegion.lat(), nearestInRegion.lon());
    }

    private static String displayStation(String name) {
        return name.endsWith("역") ? name : name.replaceFirst("\\(.*\\)$", "") + "역";
    }

    // ------------------------------------------------------------ 도보 (명세서 4.3, 10.5)

    public enum WalkQuality { MEASURED, ESTIMATED, MISSING }

    /** @param minutes 총 도보 (MISSING 이면 null) */
    public record Walk(Integer minutes, WalkQuality quality) {
    }

    /**
     * 총 도보 = 응답의 환승 도보 + 처음 도보(출발 → 첫 승차 좌표) + 마지막 도보(마지막 하차 좌표 → 도착 역).
     * 승하차 좌표가 없으면 MISSING.
     */
    public static Walk walk(Origin o, StationArea destination, RouteResult r, boolean walkOnly) {
        if (walkOnly) {
            return new Walk(r.minutes(), WalkQuality.ESTIMATED);
        }
        RoutePoint first = null;
        RoutePoint last = null;
        for (RouteLeg leg : r.legs()) {
            if (leg.mode() == Mode.WALKING || leg.mode() == Mode.UNKNOWN || leg.points().isEmpty()) {
                continue;
            }
            if (first == null) {
                first = leg.points().get(0);
            }
            last = leg.points().get(leg.points().size() - 1);
        }
        if (first == null || r.walkingMinutes() == null) {
            return new Walk(null, WalkQuality.MISSING);
        }
        double firstWalk = walkMinutes(StationArea.distanceMeters(o.lat(), o.lng(), first.lat(), first.lng()));
        double lastWalk = walkMinutes(StationArea.distanceMeters(last.lat(), last.lng(),
                destination.destLat(), destination.destLon()));
        return new Walk((int) Math.round(r.walkingMinutes() + firstWalk + lastWalk), WalkQuality.ESTIMATED);
    }

    public enum WalkVerdict { PASS, PASS_NEAR_LIMIT, PASS_UNKNOWN, FAIL }

    /** 명세서 10.5 "추정 도보와 도보 제한" 표. 실측에는 여유를 주지 않는다. */
    public static WalkVerdict judge(Walk w, Integer limit) {
        if (limit == null) {
            return WalkVerdict.PASS;
        }
        return switch (w.quality()) {
            case MISSING -> WalkVerdict.PASS_UNKNOWN;
            case MEASURED -> w.minutes() <= limit ? WalkVerdict.PASS : WalkVerdict.FAIL;
            case ESTIMATED -> w.minutes() <= limit ? WalkVerdict.PASS
                    : w.minutes() <= limit + WALK_MARGIN_MINUTES ? WalkVerdict.PASS_NEAR_LIMIT : WalkVerdict.FAIL;
        };
    }
}
