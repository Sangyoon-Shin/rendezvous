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
