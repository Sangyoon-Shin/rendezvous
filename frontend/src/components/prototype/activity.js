/**
 * 상권 활성도 5단계 (D-107). 활성도 = 상권 반경 500m 음식점 · 주점 · 카페 수를 수도권 역 638곳과 비교한 순위.
 * 후보로 뽑히는 역은 대부분 상위권이라 20%씩 똑같이 나누지 않고 위쪽을 더 잘게 나눈다 [가설].
 */
const LEVELS = [
  { level: 5, top: 5, label: '아주 활발해요' },
  { level: 4, top: 15, label: '활발해요' },
  { level: 3, top: 35, label: '적당해요' },
  { level: 2, top: 65, label: '한가한 편이에요' },
  { level: 1, top: 100, label: '한적해요' },
]

/** @param {number | null | undefined} topPercent 상위 몇 % (1 ~ 100) */
export function activityLevel(topPercent) {
  if (topPercent == null) return null
  return LEVELS.find((l) => topPercent <= l.top) ?? LEVELS.at(-1)
}
