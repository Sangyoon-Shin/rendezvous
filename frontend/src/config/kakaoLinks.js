/**
 * 카카오맵 공개 링크 (API 호출·키 없음). 휴대폰에서는 카카오맵 앱이 열리고, 출발지는 그 사람의 현재 위치가 된다.
 * https://apis.map.kakao.com/web/guide/#bigmapurl
 */

/** 역 이름을 지도 표시용으로: "종각" → "종각역", "서울역"·"신촌(지하)역" 처럼 이미 역이면 그대로 */
export function stationLabel(name) {
  if (!name) return ''
  return /역(\(|$)/.test(name) ? name : `${name}역`
}

/** 그 지점까지 길찾기 */
export function directionsUrl(name, lat, lng, isStation = true) {
  return `https://map.kakao.com/link/to/${encodeURIComponent(isStation ? stationLabel(name) : name)},${lat},${lng}`
}

/** 좌표를 모를 때: 이름으로 검색 */
export function searchUrl(name) {
  return `https://map.kakao.com/link/search/${encodeURIComponent(stationLabel(name))}`
}
