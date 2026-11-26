/**
 * 카카오맵 링크 (R-43). 리뷰·영업시간·사진은 API 로 받을 수 없어 카카오맵 장소 페이지로 보낸다.
 * placeId 는 "kakao:12345" 모양.
 */
export function kakaoId(placeId) {
  const m = /^kakao:(\d+)$/.exec(placeId || '')
  return m ? m[1] : null
}

/** 장소 페이지 (리뷰·영업시간·사진). */
export function placePageUrl(place) {
  if (place.placeUrl) return place.placeUrl.replace(/^http:\/\//, 'https://')
  const id = kakaoId(place.placeId)
  return id ? `https://place.map.kakao.com/${id}` : null
}

/** 카카오맵 길찾기 (도착지를 이 장소로). */
export function directionsUrl(place) {
  const id = kakaoId(place.placeId)
  return id ? `https://map.kakao.com/link/to/${id}` : null
}

/** 전화 링크용 숫자만. */
export function telHref(phone) {
  const digits = (phone || '').replace(/[^\d+]/g, '')
  return digits ? `tel:${digits}` : null
}
