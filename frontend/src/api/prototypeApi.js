import { http } from './http'

/**
 * 1단계 프로토타입 추천 API (명세서 v2.5 21.2, stage1-decisions D-17).
 * 추천은 실제 경로 조회를 기다리는 동기 요청이라 기본 타임아웃보다 길게 둔다.
 */
const RECOMMEND_TIMEOUT_MS = 90_000

/** 출발역 목록 (서울). [{ id, name, lines }] */
export async function fetchStations() {
  const { data } = await http.get('/api/prototype/stations')
  return data
}

/** 세부 목적. [{ code, label }] */
export async function fetchPurposes() {
  const { data } = await http.get('/api/prototype/purposes')
  return data
}

/**
 * @param {{ subpurposeCode: string, participants: Array<{nickname, originStationId, maxTravelMinutes, maxTransfers?}> }} request
 */
export async function requestRecommendation(request, midpoint = false) {
  const path = midpoint ? '/api/prototype/recommendations/midpoint' : '/api/prototype/recommendations'
  const { data } = await http.post(path, request, { timeout: RECOMMEND_TIMEOUT_MS })
  return data
}
