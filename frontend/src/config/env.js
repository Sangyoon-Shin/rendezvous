// 환경 변수는 이 파일에서만 읽는다. 다른 모듈은 env 객체를 import 한다.
const raw = import.meta.env

export const env = Object.freeze({
  apiBaseUrl: raw.VITE_API_BASE_URL || 'http://localhost:8080',
  apiTimeoutMs: Number(raw.VITE_API_TIMEOUT_MS) || 10000,
  kakaoMapAppKey: raw.VITE_KAKAO_MAP_APP_KEY || '',
})

/** 외부 연동 상태: 키가 없으면 'NOT_CONNECTED' 로 화면에 명시한다. */
export const integrations = Object.freeze({
  kakaoMap: env.kakaoMapAppKey ? 'CONFIGURED' : 'NOT_CONNECTED',
})
