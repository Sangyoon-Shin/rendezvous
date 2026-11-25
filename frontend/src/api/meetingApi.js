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
export async function createMeeting({ subpurposeCode, title, customPurpose = null }) {
  const { data } = await http.post('/api/meetings', { subpurposeCode, title, customPurpose })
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
export async function startMeetingRecommendation(shareToken, hostToken) {
  const { data } = await http.post(path(shareToken) + '/recommendations', null, { headers: auth(hostToken) })
  return data
}

/** 추천 상태·결과. 참여자 토큰이 있으면 본인 경로 상세가 포함된다 */
export async function fetchMeetingRecommendation(id, shareToken, participantToken) {
  const { data } = await http.get('/api/recommendations/' + encodeURIComponent(id), {
    headers: { 'X-Share-Token': shareToken, ...auth(participantToken) },
  })
  return data
}
