/**
 * 도착 지점 안내 (D-36). 상권 중심이 역에서 떨어진 후보(kind = AREA)는 "역에서 걸어서 약 N분, 음식점이 모인 곳"으로 안내한다.
 * 역이 도착점이면 빈 문자열.
 */
export function arrivalNote(card) {
  const p = card?.arrivalPoint
  if (p?.walkCourse) return `만날 곳 · ${p.walkCourse.meetingPoint}`
  if (p?.kind !== 'AREA') return ''
  const walk = p.walkFromStationMinutes ? `걸어서 약 ${Math.round(p.walkFromStationMinutes)}분` : '걸어서 조금'
  return `${card.displayName}에서 ${walk} 떨어진, 음식점이 모인 곳 기준이에요.`
}

/** 지도 이름표용 짧은 표기 ("인하대역 쪽 상권"). */
export function arrivalLabel(card) {
  if (card?.arrivalPoint?.walkCourse) return card.arrivalPoint.walkCourse.meetingPoint
  return card?.arrivalPoint?.kind === 'AREA' ? card.displayName + ' 쪽 상권' : card.displayName
}
