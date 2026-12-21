export function recommendationList(result, comparison = false) {
  const balanced = !comparison && Boolean(result?.balancedRecommendations?.length)
  const cards = balanced ? result.balancedRecommendations : result?.recommendations ?? []
  return { balanced, cards: cards.slice(0, 5) }
}

// 공개된 시간과 목적 지표만 사용한다. 세 번째부터는 종합 점수 순서와 다를 수 있다.
export function balancedReason(card) {
  const minutes = card.participants.map((p) => p.durationMinutes)
  const average = Math.round(minutes.reduce((sum, t) => sum + t, 0) / minutes.length * 10) / 10
  const gap = card.travel.spreadMinutes
  const fit = Number(card.scores.activity.toFixed(1))
  const time = card.travel.estimated ? '예상 이동시간' : '이동시간'
  if (card.rank === 3) return `평균 ${time}을 우선했어요. 평균 ${average}분, 가장 멀리서 오는 분은 ${card.travel.maxMinutes}분이에요.`
  if (card.rank === 4) return `함께 비교해 보세요. ${time}은 최단 ${Math.min(...minutes)}분, 최장 ${card.travel.maxMinutes}분으로 ${gap}분 차이예요.`
  if (card.rank === 5) return `목적 적합도 ${fit}점으로 상권을 우선했어요. 평균 ${time}은 ${average}분이에요.`
  return `목적 적합도 ${fit}점에 평균 ${time} ${average}분과 일행 간 최대 차이 ${gap}분을 반영했어요.`
}

export function visibleCandidates(cards, expanded) {
  return expanded ? cards : cards.slice(0, 3)
}

export function historyCandidates(cards) {
  const key = cards.some(c => c.balancedRank) ? 'balancedRank' : 'rank'
  return cards.filter(c => c[key]).map(c => ({ ...c, rank: c[key] })).sort((a, b) => a.rank - b.rank)
}
