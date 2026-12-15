import { http } from './http'

/**
 * 모임 API (명세서 15·18장). 공유 토큰은 주소에, 주최자·참여자 토큰은 Authorization 헤더로만 보낸다 (URL 에 넣지 않음).
 */
const auth = (token) => (token ? { Authorization: 'Bearer ' + token } : {})
const path = (shareToken) => '/api/meetings/' + encodeURIComponent(shareToken)

/**
 * { shareToken, hostToken, meeting }
 * customPurpose: 직접 입력 목적의 해석 결과 { themeCode, keyword, source } (D-40). 입력 원문은 보내지 않는다.
 */
export async function createMeeting({ subpurposeCode, title, customPurpose = null, schedule = null }) {
  // schedule: 시간 정하는 방식 (W-5) { mode: 'POLL', candidateDates } | { mode: 'HOST', time: { date, start, end } }
  const { data } = await http.post('/api/meetings', { subpurposeCode, title, customPurpose, schedule })
  return data
}

export async function fetchMeeting(shareToken, token) {
  const { data } = await http.get(path(shareToken), { headers: auth(token) })
  return data
}

/**
 * 주최자: 모임 목적·제목 바꾸기. subpurposeCode 를 보내면 customPurpose 도 함께 바뀐다 (null 이면 직접 입력 해석을 지움, D-40).
 */
export async function updateMeeting(shareToken, hostToken, { subpurposeCode, title, customPurpose = null }) {
  const { data } = await http.patch(path(shareToken), { subpurposeCode, title, customPurpose }, { headers: auth(hostToken) })
  return data
}

export async function deleteMeeting(shareToken, hostToken) {
  await http.delete(path(shareToken), { headers: auth(hostToken) })
}

/** 주최자가 참여자를 직접 추가 (D-56). 그 사람의 토큰은 돌려받지 않는다 → participant */
export async function addParticipantByHost(shareToken, hostToken, body) {
  const { data } = await http.post(path(shareToken) + '/participants/by-host', body, { headers: auth(hostToken) })
  return data
}

/** { participantToken, participant } */
export async function joinMeeting(shareToken, body) {
  const { data } = await http.post(path(shareToken) + '/participants', body)
  return data
}

export async function updateParticipant(id, participantToken, body) {
  const { data } = await http.patch('/api/participants/' + id, body, { headers: auth(participantToken) })
  return data
}

/** 본인(참여자 토큰) 또는 주최자(주최자 토큰)가 삭제 */
export async function removeParticipant(id, token) {
  await http.delete('/api/participants/' + id, { headers: auth(token) })
}

/** 주최자: 추천 실행 → { jobId, status } (실행 중이면 그 작업) */
export async function startMeetingRecommendation(shareToken, hostToken, excludeStationIds = []) {
  const body = excludeStationIds.length ? { excludeStationIds } : null   // D-57: 뺄 후보
  const { data } = await http.post(path(shareToken) + '/recommendations', body, { headers: auth(hostToken) })
  return data
}

/** 추천 상태·결과. 참여자 토큰이 있으면 본인 경로 상세가 포함된다 */
export async function fetchMeetingRecommendation(id, shareToken, participantToken, hostToken) {
  const { data } = await http.get('/api/recommendations/' + encodeURIComponent(id), {
    // 주최자 토큰(선택): 주최자가 직접 넣은 참여자의 경로를 전체로 받는다 (D-59)
    headers: { 'X-Share-Token': shareToken, ...auth(participantToken), ...(hostToken ? { 'X-Host-Token': hostToken } : {}) },
  })
  return data
}

// ------------------------------------------------------------ 투표·확정 (D-54). 모두 갱신된 모임 정보를 돌려준다

/** 참여자: 가장 최근 추천의 후보 한 곳에 투표 (다시 보내면 바뀜) */
export async function voteCandidate(shareToken, participantToken, recommendationId, stationGroupId) {
  const { data } = await http.post(path(shareToken) + '/vote', { recommendationId, stationGroupId },
    { headers: auth(participantToken) })
  return data
}

export async function withdrawVote(shareToken, participantToken) {
  const { data } = await http.delete(path(shareToken) + '/vote', { headers: auth(participantToken) })
  return data
}

/** 주최자: 만날 곳 확정 (다시 보내면 바뀜) */
export async function confirmCandidate(shareToken, hostToken, recommendationId, stationGroupId) {
  const { data } = await http.post(path(shareToken) + '/confirmation', { recommendationId, stationGroupId },
    { headers: auth(hostToken) })
  return data
}

export async function cancelConfirmation(shareToken, hostToken) {
  const { data } = await http.delete(path(shareToken) + '/confirmation', { headers: auth(hostToken) })
  return data
}

/**
 * "더 하고 싶은 말" 미리보기 (W-7). 본인만. 원문은 이 요청에만 쓰이고 저장되지 않는다.
 * → { source: 'AI'|'UNAVAILABLE', changes, suggestions, notApplied, patch, tools }
 */
export async function previewConditions(participantId, participantToken, text) {
  const { data } = await http.post('/api/participants/' + participantId + '/conditions/preview', { text },
    { headers: auth(participantToken) })
  return data
}

/** 미리보기의 patch 를 확인 후 저장 → { participant, suggestionsAdded } */
export async function applyConditions(participantId, participantToken, patch) {
  const { data } = await http.post('/api/participants/' + participantId + '/conditions/apply', patch,
    { headers: auth(participantToken) })
  return data
}

/** 주최자: 참여자 제안 닫기 */
export async function dismissSuggestion(shareToken, hostToken, suggestionId) {
  await http.delete(path(shareToken) + '/suggestions/' + suggestionId, { headers: auth(hostToken) })
}
