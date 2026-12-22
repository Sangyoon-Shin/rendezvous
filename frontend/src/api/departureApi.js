import { http } from './http'

/** 귀가 마감 · 출발 · 귀가 API (specs/006-departure-time contracts/api.md 1 · 2). */
const auth = (token) => (token ? { Authorization: 'Bearer ' + token } : {})

/** homeBy: "HH:mm"(30분 단위) 또는 null(지움) → { participantId, homeBy } */
export async function saveHomeBy(participantId, token, homeBy) {
  const { data } = await http.put('/api/participants/' + participantId + '/home-by', { homeBy }, { headers: auth(token) })
  return data
}

/** → { ready, reason, homeBys, date, start, end, placeName, source, rows } */
export async function fetchDepartures(shareToken, token) {
  const { data } = await http.get('/api/meetings/' + encodeURIComponent(shareToken) + '/departures',
    { headers: auth(token) })
  return data
}

/** 확정한 곳까지 모두의 경로 { ready, card } (추천 결과 카드와 같은 모양). 모임 구성원만 */
export async function fetchConfirmedRoute(shareToken, token) {
  const { data } = await http.get('/api/meetings/' + encodeURIComponent(shareToken) + '/confirmed-route',
    { headers: auth(token) })
  return data
}
