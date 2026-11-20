import { http } from './http'

/**
 * 모임 API (명세서 15·18장). 공유 토큰은 주소에, 주최자·참여자 토큰은 Authorization 헤더로만 보낸다 (URL 에 넣지 않음).
 */
const auth = (token) => (token ? { Authorization: 'Bearer ' + token } : {})
const path = (shareToken) => '/api/meetings/' + encodeURIComponent(shareToken)

/** { shareToken, hostToken, meeting } */
export async function createMeeting({ subpurposeCode, title }) {
  const { data } = await http.post('/api/meetings', { subpurposeCode, title })
  return data
}

export async function fetchMeeting(shareToken, token) {
  const { data } = await http.get(path(shareToken), { headers: auth(token) })
  return data
}

export async function deleteMeeting(shareToken, hostToken) {
  await http.delete(path(shareToken), { headers: auth(hostToken) })
}

/** 주최자가 참여자를 직접 추가 (D-39). 그 사람의 토큰은 돌려받지 않는다 → participant */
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
  const body = excludeStationIds.length ? { excludeStationIds } : null   // D-40: 뺄 후보
  const { data } = await http.post(path(shareToken) + '/recommendations', body, { headers: auth(hostToken) })
  return data
}

/** 추천 상태·결과. 참여자 토큰이 있으면 본인 경로 상세가 포함된다 */
export async function fetchMeetingRecommendation(id, shareToken, participantToken, hostToken) {
  const { data } = await http.get('/api/recommendations/' + encodeURIComponent(id), {
    // 주최자 토큰(선택): 주최자가 직접 넣은 참여자의 경로를 전체로 받는다 (D-42)
    headers: { 'X-Share-Token': shareToken, ...auth(participantToken), ...(hostToken ? { 'X-Host-Token': hostToken } : {}) },
  })
  return data
}

// ------------------------------------------------------------ 투표·확정 (D-37). 모두 갱신된 모임 정보를 돌려준다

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
