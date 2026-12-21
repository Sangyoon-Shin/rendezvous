/**
 * 지도 가게 핀 (12-21 상윤): 모임 목적에 맞는 가게를 도착 지점 주변에서 브라우저가 직접 찾는다.
 * 카카오 응답은 저장하지 않는다 (명세서 17.4) — 지도에 그리고 버린다.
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

export function placeQuery(purposeCode) {
  return QUERY[purposeCode] ?? QUERY.DINING_MEAL
}

/** 최대 3쪽(45곳). 실패하면 빈 목록 — 지도 나머지는 그대로 보인다. */
export async function searchMapPlaces(sdk, purposeCode, point, radius = 700) {
  if (!sdk.services) return []
  const places = new sdk.services.Places()
  const { category, keyword } = placeQuery(purposeCode)
  const options = { location: new sdk.LatLng(point.lat, point.lng), radius, sort: sdk.services.SortBy.DISTANCE }
  const found = []
  for (let page = 1; page <= 3; page += 1) {
    const { data, last } = await new Promise((resolve) => {
      const done = (result, status, pagination) => resolve(status === sdk.services.Status.OK
        ? { data: result, last: !pagination?.hasNextPage } : { data: [], last: true })
      if (category) places.categorySearch(category, done, { ...options, page })
      else places.keywordSearch(keyword, done, { ...options, page })
    })
    found.push(...data)
    if (last) break
  }
  return found.map((p) => ({
    id: p.id,
    name: p.place_name,
    category: p.category_name?.split(' > ').pop() ?? '',
    address: p.road_address_name || p.address_name,
    distance: Number(p.distance) || null,
    url: p.place_url,
    phone: p.phone || null,
    lat: Number(p.y),
    lng: Number(p.x),
  }))
}
