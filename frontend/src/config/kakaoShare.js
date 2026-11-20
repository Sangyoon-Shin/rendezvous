import { env } from '@/config/env'

/**
 * 카카오톡 공유 (Kakao SDK for JavaScript, 지도 SDK 와 별개). JavaScript 키는 지도와 같은 앱 키를 쓴다.
 * 공유 메시지의 링크는 카카오 콘솔 [앱 > 제품 링크 관리 > 웹 도메인]에 등록한 도메인이어야 열린다.
 * 스크립트 무결성(SRI)은 2.7.4 파일에서 계산한 값 — 버전을 바꾸면 함께 바꾼다.
 */
const SDK_URL = 'https://t1.kakaocdn.net/kakao_js_sdk/2.7.4/kakao.min.js'
const SDK_INTEGRITY = 'sha384-DKYJZ8NLiK8MN4/C5P2dtSmLQ4KwPaoqAfyA/DfmEc1VDxu4yyC7wy6K1Hs90nka'
const TEXT_LIMIT = 200   // 카카오 텍스트 템플릿 최대 길이

let loading

export const kakaoShareConfigured = () => Boolean(env.kakaoMapAppKey)

// 주의: Kakao.Share 같은 기능 묶음은 Kakao.init() 을 부른 뒤에야 생긴다. 불러온 직후에는 init 만 있다
function loadSdk() {
  if (window.Kakao?.init) return Promise.resolve(window.Kakao)
  if (loading) return loading
  loading = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = SDK_URL
    script.integrity = SDK_INTEGRITY
    script.crossOrigin = 'anonymous'
    script.async = true
    script.onload = () => (window.Kakao?.init ? resolve(window.Kakao) : reject(new Error('Kakao SDK 없음')))
    script.onerror = () => reject(new Error('Kakao SDK 를 불러오지 못했어요'))
    document.head.append(script)
  }).catch((e) => {
    loading = undefined
    throw e
  })
  return loading
}

/** 카카오톡 공유 창을 연다. 키가 없거나 SDK 를 못 불러오면 예외 (호출하는 쪽이 다른 방법으로 넘어간다). */
export async function shareToKakao({ text, url, buttonTitle }) {
  if (!kakaoShareConfigured()) throw new Error('카카오 키 없음')
  const Kakao = await loadSdk()
  if (!Kakao.isInitialized()) Kakao.init(env.kakaoMapAppKey)
  if (!Kakao.Share) throw new Error('카카오톡 공유를 쓸 수 없어요')
  Kakao.Share.sendDefault({
    objectType: 'text',
    text: text.length > TEXT_LIMIT ? text.slice(0, TEXT_LIMIT - 1) + '…' : text,
    link: { webUrl: url, mobileWebUrl: url },
    buttonTitle,
  })
}
