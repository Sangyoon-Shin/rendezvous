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
    script.src = url.href
    script.async = true

    const fail = () => {
      clearTimeout(timeout)
      script.remove()
      reject(new Error('카카오 지도 SDK를 불러오지 못했습니다.'))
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

