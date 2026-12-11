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
