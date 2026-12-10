/**
 * 카카오 로그인 주소 만들기 (001-member). 다른 모듈에 의존하지 않아 node 테스트에서 바로 불러온다.
 * 로그인 뒤 돌아갈 곳은 랑데부 안의 경로만 보낸다 — 서버도 다시 검사한다 (FR-024).
 */
export function internalPath(path) {
  if (typeof path !== 'string' || !path.startsWith('/') || path.startsWith('//') || path.includes('\\')) {
    return '/'
  }
  return path
}

export function loginUrl(redirectPath = '/') {
  return '/oauth2/authorization/kakao?redirect=' + encodeURIComponent(internalPath(redirectPath))
}

/** 로그인 결과 안내 (?login=cancelled|failed, 서버 SecurityConfig 가 붙인다). */
export function loginNotice(query) {
  if (query === 'cancelled') return '카카오 로그인을 취소했어요.'
  if (query === 'failed') return '카카오 로그인에 실패했어요. 잠시 뒤 다시 시도해 주세요.'
  return null
}
