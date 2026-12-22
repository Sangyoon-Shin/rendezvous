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

const PURPOSE_WORD = {
  DRINKING_GENERAL: '술집',
  CAFE_TALK: '카페',
  HOBBY_KARAOKE: '노래방',
  HOBBY_BOARDGAME: '보드게임카페',
  SPORTS_INDOOR: '볼링장',
  STUDY_GROUP: '스터디카페',
}

/** 모임 목적으로 찾을 말: 직접 적은 목적이 있으면 그 말, 없으면 목적마다 하나 (먹는 모임은 맛집) */
export function purposeWord(purposeCode, custom = null) {
  return custom?.keyword || custom?.themeLabel || PURPOSE_WORD[purposeCode] || '맛집'
}

/** 만날 곳 + 모임 목적을 카카오맵에서 검색한 화면 (가게마다 핀이 뜬다) */
export function placeSearchUrl(name, word) {
  return `https://map.kakao.com/link/search/${encodeURIComponent(`${name} ${word}`)}`
}

/** 좌표를 모를 때: 이름으로 검색 */
export function searchUrl(name) {
  return `https://map.kakao.com/link/search/${encodeURIComponent(stationLabel(name))}`
}
