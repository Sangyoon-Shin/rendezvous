/**
 * 모임별 토큰 보관 (명세서 15.1: 주최자·참여자 토큰은 그 사람 브라우저 localStorage).
 * 키는 공유 토큰별. 좌표는 저장하지 않는다.
 */
const KEY = (share) => 'meetpoint.meeting.' + share

export function loadTokens(share) {
  try {
    return JSON.parse(localStorage.getItem(KEY(share)) || '{}')
  } catch {
    return {}
  }
}

export function saveTokens(share, patch) {
  const next = { ...loadTokens(share), ...patch }
  Object.keys(next).forEach((k) => next[k] == null && delete next[k])
  try {
    localStorage.setItem(KEY(share), JSON.stringify(next))
  } catch {
    // 저장 공간을 못 쓰는 환경: 이 탭에서만 유지된다
  }
  return next
}

export function forgetMeeting(share) {
  try {
    localStorage.removeItem(KEY(share))
  } catch {
    // 무시
  }
}

/** 주최자 링크(#host=...)로 들어오면 토큰을 저장하고 주소창에서 지운다 (서버로 가지 않는 # 부분). */
export function takeHostTokenFromHash(share) {
  const m = /(?:^|[#&])host=([A-Za-z0-9_-]{20,})/.exec(window.location.hash)
  if (!m) return null
  saveTokens(share, { hostToken: m[1] })
  history.replaceState(null, '', window.location.pathname + window.location.search)
  return m[1]
}
