import { http } from './http'

/**
 * 모임 시간 조율 API (specs/003-schedule contracts/api.md). 회원은 세션 쿠키, 비회원 참여자 · 예전 방식 주최자는 토큰.
 * 응답이 지워지는 변경 · 안 되는 사람이 있는 확정은 { applied: false, confirmation } 으로 돌아오고,
 * 확인을 받은 뒤 confirm: true 로 다시 보낸다 (research R7).
 */
const auth = (token) => (token ? { Authorization: 'Bearer ' + token } : {})
const path = (shareToken) => '/api/meetings/' + encodeURIComponent(shareToken) + '/schedule'

export async function fetchSchedule(shareToken, token) {
  const { data } = await http.get(path(shareToken), { headers: auth(token) })
  return data
}

/** 방장: { mode: 'POLL', candidateDates } 또는 { mode: 'HOST', time: { date, start, end } } → ApplyResult */
export async function updateSchedule(shareToken, hostToken, body, confirm = false) {
  const { data } = await http.put(path(shareToken), { ...body, confirm }, { headers: auth(hostToken) })
  return data
}

/** days: { "YYYY-MM-DD": { type: 'RANGES' | 'ALL_DAY' | 'NONE', ranges: [{ start, end }] } } → ScheduleView */
export async function saveAvailability(participantId, token, days) {
  const { data } = await http.put('/api/participants/' + participantId + '/availability', { days }, { headers: auth(token) })
  return data
}

/** 방장: 시간 확정 → ApplyResult */
export async function confirmTime(shareToken, hostToken, { date, start, end }, confirm = false) {
  const { data } = await http.post(path(shareToken) + '/confirmation', { date, start, end, confirm },
    { headers: auth(hostToken) })
  return data
}

export async function unconfirmTime(shareToken, hostToken) {
  const { data } = await http.delete(path(shareToken) + '/confirmation', { headers: auth(hostToken) })
  return data
}

/** answer: 'YES' | 'NO' → ScheduleView */
export async function saveAttendance(participantId, token, answer) {
  const { data } = await http.put('/api/participants/' + participantId + '/attendance', { answer }, { headers: auth(token) })
  return data
}
