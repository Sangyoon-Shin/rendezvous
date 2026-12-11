// 환경 변수는 이 파일에서만 읽는다. 다른 모듈은 env 객체를 import 한다.
const raw = import.meta.env

export const env = Object.freeze({
  // 비우면 같은 출처(개발 서버는 Vite 프록시로 백엔드에 전달, 001-member research R3)
  apiBaseUrl: raw.VITE_API_BASE_URL ?? '',
  apiTimeoutMs: Number(raw.VITE_API_TIMEOUT_MS) || 10000,
  kakaoMapAppKey: raw.VITE_KAKAO_MAP_APP_KEY || '',
})

/** 외부 연동 상태: 키가 없으면 'NOT_CONNECTED' 로 화면에 명시한다. */
export const integrations = Object.freeze({
  kakaoMap: env.kakaoMapAppKey ? 'CONFIGURED' : 'NOT_CONNECTED',
})
