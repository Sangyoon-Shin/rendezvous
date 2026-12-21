import { env } from '@/config/env'

let loading

export function loadKakaoMaps() {
  if (window.kakao?.maps?.Map) return Promise.resolve(window.kakao.maps)
  if (loading) return loading

  loading = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    const url = new URL('https://dapi.kakao.com/v2/maps/sdk.js')
    url.searchParams.set('appkey', env.kakaoMapAppKey)
    url.searchParams.set('autoload', 'false')
    // 12-21: 가게 핀 묶음(clusterer)과 주변 가게 검색(services).
    // 쉼표를 %2C 로 바꾸면 카카오가 라이브러리 이름을 못 읽어 지도 전체가 안 뜬다 — 쉼표 그대로 붙인다
    script.src = url.href + '&libraries=clusterer,services'
    script.async = true

    const fail = () => {
      clearTimeout(timeout)
      script.remove()
      reject(new Error('카카오 지도를 불러오지 못했어요.'))
    }
    const timeout = setTimeout(fail, 10000)
    script.onerror = fail
    script.onload = () => {
      if (!window.kakao?.maps?.load) {
        fail()
        return
      }
      window.kakao.maps.load(() => {
        if (!window.kakao.maps.Map) {
          fail()
          return
        }
        clearTimeout(timeout)
        resolve(window.kakao.maps)
      })
    }
    document.head.append(script)
  }).catch((error) => {
    loading = undefined
    throw error
  })
  return loading
}

