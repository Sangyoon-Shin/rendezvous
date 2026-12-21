/**
 * 지도 가게 핀 (12-21 상윤): 모임 목적에 맞는 가게를 도착 지점 주변에서 브라우저가 직접 찾는다.
 * 카카오 응답은 저장하지 않는다 (명세서 17.4) — 지도에 그리고 버린다 (같은 화면 안에서만 잠깐 기억).
 *
 * 카카오 장소 검색은 한 번에 최대 45곳(15곳 × 3쪽)이라, 주변을 네 칸으로 나눠 찾고
 * 꽉 찬 칸(45곳)은 다시 네 칸으로 나눈다. 그래서 번화가에서도 실제 분포대로 묶음이 갈라진다.
 */
const QUERY = {
  DINING_MEAL: { category: 'FD6' },
  SOCIAL_GENERAL: { category: 'FD6' },
  CAFE_TALK: { category: 'CE7' },
  DRINKING_GENERAL: { keyword: '술집' },
  HOBBY_KARAOKE: { keyword: '노래방' },
  STUDY_GROUP: { keyword: '스터디카페' },
  SPORTS_INDOOR: { keyword: '볼링장' },
  HOBBY_BOARDGAME: { keyword: '보드게임카페' },
}
const PAGE_LIMIT = 3
const SPLIT_DEPTH = 1
const cache = new Map()

export function placeQuery(purposeCode) {
  return QUERY[purposeCode] ?? QUERY.DINING_MEAL
}

function meters(a, b) {
  const rad = Math.PI / 180
  const x = (b.lng - a.lng) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  const y = (b.lat - a.lat) * rad
  return Math.round(Math.sqrt(x * x + y * y) * 6371000)
}

function toPlace(p, center) {
  const place = {
    id: p.id,
    name: p.place_name,
    category: p.category_name?.split(' > ').pop() ?? '',
    address: p.road_address_name || p.address_name,
    url: p.place_url,
    phone: p.phone || null,
    lat: Number(p.y),
    lng: Number(p.x),
  }
  place.distance = meters(center, place)
  return place
}

/** 한 칸(사각형)을 최대 3쪽까지. full = 45곳을 다 채워 더 있을 수 있음 */
async function searchRect(sdk, places, query, rect) {
  const bounds = new sdk.LatLngBounds(new sdk.LatLng(rect.s, rect.w), new sdk.LatLng(rect.n, rect.e))
  const found = []
  let full = false
  for (let page = 1; page <= PAGE_LIMIT; page += 1) {
    const { data, more } = await new Promise((resolve) => {
      const done = (result, status, pagination) => resolve(status === sdk.services.Status.OK
        ? { data: result, more: Boolean(pagination?.hasNextPage) } : { data: [], more: false })
      if (query.category) places.categorySearch(query.category, done, { bounds, page })
      else places.keywordSearch(query.keyword, done, { bounds, page })
    })
    found.push(...data)
    if (!more) break
    if (page === PAGE_LIMIT) full = true
  }
  return { found, full }
}

function quarters(rect) {
  const midLat = (rect.s + rect.n) / 2
  const midLng = (rect.w + rect.e) / 2
  return [
    { s: midLat, n: rect.n, w: rect.w, e: midLng }, { s: midLat, n: rect.n, w: midLng, e: rect.e },
    { s: rect.s, n: midLat, w: rect.w, e: midLng }, { s: rect.s, n: midLat, w: midLng, e: rect.e },
  ]
}

/**
 * 도착 지점 주변(기본 반경 약 800m 사각형)의 목적 가게.
 * pickNames: 가볼만한 곳 목록 가게 — 주변 검색에 빠졌으면 이름으로 한 번 더 찾아 꼭 넣는다.
 */
export async function searchMapPlaces(sdk, purposeCode, point, { radius = 800, picks = [] } = {}) {
  if (!sdk.services) return []
  const key = [purposeCode, point.lat.toFixed(5), point.lng.toFixed(5), radius].join('|')
  if (cache.has(key)) return cache.get(key)
  const places = new sdk.services.Places()
  const query = placeQuery(purposeCode)
  const dLat = radius / 111000
  const dLng = radius / (111000 * Math.cos(point.lat * Math.PI / 180))
  const whole = { s: point.lat - dLat, n: point.lat + dLat, w: point.lng - dLng, e: point.lng + dLng }

  const byId = new Map()
  const add = (list) => list.forEach((p) => byId.has(p.id) || byId.set(p.id, toPlace(p, point)))
  for (const rect of quarters(whole)) {
    const { found, full } = await searchRect(sdk, places, query, rect)
    add(found)
    if (full && SPLIT_DEPTH > 0) {
      for (const sub of quarters(rect)) add((await searchRect(sdk, places, query, sub)).found)
    }
  }
  // 가볼만한 곳 목록 가게가 빠졌으면 이름으로 찾아 넣는다 (★ 핀이 꼭 보이게)
  for (const pick of picks) {
    const id = String(pick.placeId ?? '').replace(/^kakao:/, '')
    if (!id || byId.has(id)) continue
    const hit = await new Promise((resolve) => places.keywordSearch(pick.name, (result, status) =>
      resolve(status === sdk.services.Status.OK ? result.find((p) => p.id === id) : null),
    { location: new sdk.LatLng(point.lat, point.lng), radius: 2000 }))
    if (hit) add([hit])
  }
  const list = [...byId.values()]
  cache.set(key, list)
  return list
}
