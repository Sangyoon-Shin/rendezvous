/** "홍대입구역 근처" → "홍대입구역" */
export const stationText = (name) => String(name ?? '').replace(/\s*근처$/, '')

/** 역 목록의 "잠실(송파구청)"도 화면의 "잠실역"과 같은 역 */
const bare = (name) => stationText(name).replace(/\(.*?\)/g, '').replace(/역$/, '')

/**
 * 역 이름으로 노선 찾기. 이름이 같은 역(신촌 2호선 · 경의중앙선)은 좌표가 있으면 가까운 쪽, 없으면 표시하지 않는다.
 * 역이 아닌 출발지(주소 · 장소)는 빈 목록.
 */
export function linesOf(stations, name, point) {
  if (!/역$/.test(stationText(name)) && !stations.some((s) => s.name === name)) return []
  const same = stations.filter((s) => bare(s.name) === bare(name))
  if (same.length <= 1) return same[0]?.lines ?? []
  if (!Number.isFinite(point?.lat) || !Number.isFinite(point?.lng)) return []
  const far = (s) => (s.lat - point.lat) ** 2 + ((s.lng - point.lng) * 0.79) ** 2
  return same.reduce((a, b) => (far(b) < far(a) ? b : a)).lines
}
