import { http } from './http'

/**
 * 회원 API (specs/001-member/contracts/api.md). 로그인은 세션 쿠키라 헤더를 따로 붙이지 않는다.
 * 변경 요청의 CSRF 헤더(X-XSRF-TOKEN)는 axios 가 같은 출처 요청에 자동으로 붙인다.
 */

/** 로그인 회원 { id, nickname, createdAt }. 비로그인이면 null. */
export async function fetchMe() {
  try {
    const { data } = await http.get('/api/me')
    return data
  } catch (e) {
    if (e.status === 401) return null
    throw e
  }
}

export async function logout() {
  await http.post('/api/auth/logout')
}

export async function updateMe(nickname) {
  const { data } = await http.patch('/api/me', { nickname })
  return data
}

/** 이 브라우저의 비회원 참여를 내 계정에 연결 → participant */
export async function claimParticipation(shareToken, participantToken) {
  const { data } = await http.post('/api/me/participations/claim', { shareToken, participantToken })
  return data
}

/** 탈퇴 (확정 전 주최 모임이 있으면 409 HOSTING_ACTIVE_MEETINGS) */
export async function withdraw() {
  await http.delete('/api/me')
}

// ------------------------------------------------------------ 내 장소 (US4)

/** [{ id, label, displayName, lat, lng }] — 본인에게만 내려온다 */
export async function fetchPlaces() {
  const { data } = await http.get('/api/me/places')
  return data
}

export async function addPlace({ label, displayName, lat, lng }) {
  const { data } = await http.post('/api/me/places', { label, displayName, lat, lng })
  return data
}

export async function updatePlace(id, { label, displayName, lat, lng }) {
  const { data } = await http.patch('/api/me/places/' + id, { label, displayName, lat, lng })
  return data
}

export async function deletePlace(id) {
  await http.delete('/api/me/places/' + id)
}

// ------------------------------------------------------------ 내 모임 (US5)

/** [{ shareToken, title, purposeLabel, role: HOST|PARTICIPANT, status: OPEN|CONFIRMED, confirmedStationName, createdAt }] */
export async function fetchMyMeetings() {
  const { data } = await http.get('/api/me/meetings')
  return data
}

/** 프로필 사진 (12-21): { version } — 없으면 version null */
export async function fetchAvatarInfo() {
  const { data } = await http.get('/api/me/avatar/info')
  return data
}

/** 이미지 Blob(PNG · JPEG · WebP, 300KB 이하)을 그대로 올린다 */
export async function uploadAvatar(blob) {
  await http.put('/api/me/avatar', blob, { headers: { 'Content-Type': blob.type || 'image/png' } })
}

export async function deleteAvatar() {
  await http.delete('/api/me/avatar')
}

export const myAvatarUrl = (version) => (version ? `/api/me/avatar?v=${version}` : null)
export const friendAvatarUrl = (code) => `/api/me/friends/${encodeURIComponent(code)}/avatar`
