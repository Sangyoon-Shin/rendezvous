import { http } from './http'

/**
 * 1단계 프로토타입 추천 API (명세서 v2.5 21.2, stage1-decisions D-17).
 * 화면은 비동기 작업(시작 → 1초마다 진행 조회)을 쓴다. 동기 추천은 실제 경로를 기다리므로 타임아웃을 길게 둔다.
 */
const RECOMMEND_TIMEOUT_MS = 90_000

/** 출발역 목록 (수도권: 서울·경기·인천). [{ id, name, lines }] */
export async function fetchStations() {
  const { data } = await http.get('/api/prototype/stations')
  return data
}

/** 역 이름 옆 노선 로고를 그릴 때 쓰는 역 목록 (한 번만 받는다. 못 받으면 빈 목록이고 다음에 다시 받는다) */
let stationList
export function stationsOnce() {
  stationList ??= fetchStations().catch(() => {
    stationList = undefined
    return []
  })
  return stationList
}

/**
 * 출발지 검색 (역 → 장소 → 주소, 수도권만). 검색어는 서버 로그에 남지 않는다.
 * [{ kind, label, detail, lat, lng, stationId, nearStation }]
 */
export async function searchLocations(query) {
  const { data } = await http.get('/api/locations/search', { params: { query } })
  return data
}

/**
 * 추천 역 근처(반경 500m) 장소 검색 (R-43). 검색어는 서버 로그에 남지 않는다.
 * { areaId, areaName, status: OK|NONE|UNAVAILABLE, radiusMeters, places: [{ placeId, name, category, address, walkMinutes, placeUrl, phone }], page, hasMore }
 * page: 다시 찾기로 다음 가게들을 받을 때 (1~3)
 */
export async function searchNearbyPlaces(areaId, query, page = 1) {
  const { data } = await http.get('/api/locations/nearby', { params: { areaId, query, page } })
  return data
}

/** 가게 사진 한 장 { url, source } (없으면 url null). 같은 가게는 브라우저가 하루 캐시한다 */
const photoCache = new Map()
export function fetchPlacePhoto(name, address) {
  const key = `${name}|${address ?? ''}`
  if (!photoCache.has(key)) {
    photoCache.set(key, http.get('/api/locations/place-photo', { params: { name, address } })
      .then(({ data }) => data)
      .catch(() => ({ url: null })))
  }
  return photoCache.get(key)
}

/** 추천 카드 상권 소개글 { name, story, tags[], source: LLM|RULE } (상권 없으면 null) */
const storyCache = new Map()
export function fetchAreaStory(areaId, purpose) {
  const key = `${areaId}|${purpose ?? ''}`
  if (!storyCache.has(key)) {
    storyCache.set(key, http.get(`/api/areas/${encodeURIComponent(areaId)}/story`, { params: { purpose } })
      .then(({ status, data }) => (status === 204 ? null : data))
      .catch(() => null))
  }
  return storyCache.get(key)
}

/** 세부 목적. [{ code, label }] */
export async function fetchPurposes() {
  const { data } = await http.get('/api/prototype/purposes')
  return data
}

/**
 * 직접 입력한 모임 목적 해석 (D-40): 사전 → 사전에 없으면 AI. 글은 해석에만 쓰고 서버에 저장하지 않는다.
 * { purpose, purposeLabel, themeCode, themeLabel, keyword, source, storeBasis, message }
 */
export async function interpretPurpose(text, selected) {
  const { data } = await http.post('/api/prototype/purposes/interpret', { text, selected })
  return data
}

/**
 * 동기 추천 (기준 결과 도구·디버깅용). 화면은 아래 비동기 작업을 쓴다.
 * @param {{ subpurposeCode: string, participants: Array<{nickname, origin: {label, lat, lng}, maxTravelMinutes, maxTransfers?, maxWalkingMinutes?}> }} request
 */
export async function requestRecommendation(request, midpoint = false) {
  const path = midpoint ? '/api/prototype/recommendations/midpoint' : '/api/prototype/recommendations'
  const { data } = await http.post(path, request, { timeout: RECOMMEND_TIMEOUT_MS })
  return data
}

/**
 * 비동기 추천 시작 (명세서 14장). 바로 { jobId, status: 'PENDING' } 을 받는다.
 * 입력 오류(출발지가 범위 밖 등)는 여기서 ApiError 로 난다.
 */
export async function startRecommendationJob(request, midpoint = false) {
  const { data } = await http.post('/api/prototype/recommendation-jobs', request, {
    params: { method: midpoint ? 'MIDPOINT' : 'PURPOSE_FIT' },
  })
  return data
}

/** { jobId, status, progress: { stage, routesDone, routesTotal }, result?, error? } */
export async function fetchRecommendationJob(jobId) {
  const { data } = await http.get('/api/prototype/recommendation-jobs/' + encodeURIComponent(jobId))
  return data
}
