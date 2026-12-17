/**
 * 가게 좋아요 (W-9.6). 이 브라우저에만 저장한다 — 카카오 장소 결과는 서버 · DB 에 저장하지 않는다 (명세서 17.4).
 * 가게 id 와 이름만 둔다 (좌표 · 주소 · 전화는 두지 않음). 저장이 막힌 브라우저에서는 이번 화면에서만 기억한다.
 */
const KEY = 'rdv-liked-places'
let memory = null

function read() {
  if (memory) return memory
  try {
    memory = JSON.parse(localStorage.getItem(KEY) || '{}')
  } catch {
    memory = {}
  }
  return memory
}

export function isFavoritePlace(placeId) {
  return Boolean(placeId && read()[placeId])
}

/** @returns 바꾼 뒤 좋아요 상태 */
export function toggleFavoritePlace(place) {
  const all = read()
  if (all[place.placeId]) delete all[place.placeId]
  else all[place.placeId] = { name: place.name, at: Date.now() }
  try {
    localStorage.setItem(KEY, JSON.stringify(all))
  } catch {
    /* 저장 못 해도 화면 안에서는 동작 */
  }
  return Boolean(all[place.placeId])
}
