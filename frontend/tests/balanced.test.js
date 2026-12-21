import test from 'node:test'
import assert from 'node:assert/strict'
import { recommendationList, visibleCandidates, balancedReason, historyCandidates } from '../src/components/prototype/balanced.js'

test('균형 후보 3곳 먼저 노출하고 최대 5곳으로 확장', () => {
  const cards = [1, 2, 3, 4, 5]
  assert.deepEqual(visibleCandidates(cards, false), [1, 2, 3])
  assert.deepEqual(visibleCandidates(cards, true), cards)
  assert.deepEqual(visibleCandidates([1], false), [1])
})

test('추정 시간과 목적 점수로 설명하고 참여자 이름은 드러내지 않는다', () => {
  const card = { scores: { activity: 69.4 }, rank: 1, travel: { estimated: true, maxMinutes: 27, spreadMinutes: 8 },
    participants: [{ nickname: '가나다', durationMinutes: 27 }, { durationMinutes: 19 }] }
  assert.match(balancedReason(card), /69.4점.*예상 이동시간 23분.*8분/)
  for (let rank = 1; rank <= 5; rank++) assert.doesNotMatch(balancedReason({ ...card, rank }), /가나다|NaN|undefined/)
})

test('기록에 균형 순위가 있으면 우선하며 이전 기록은 기존 순위를 유지', () => {
  const old = [{ rank: 1 }, { rank: null }]
  assert.deepEqual(historyCandidates(old), [{ rank: 1 }])
  const cards = [{ rank: 1, balancedRank: 2 }, { rank: null, balancedRank: 1 }]
  assert.deepEqual(historyCandidates(cards).map(x => x.balancedRank), [1, 2])
  assert.equal(cards[0].rank, 1)
})

test('통합 추천은 다른 목록을 섞지 않고 5곳까지만 사용한다', () => {
  const result = { balancedRecommendations: [1,2,3,4,5,6], recommendations: [7], nearbyRecommendations: [8] }
  assert.deepEqual(recommendationList(result), { balanced: true, cards: [1,2,3,4,5] })
  assert.deepEqual(recommendationList(result, true), { balanced: false, cards: [7] })
  assert.deepEqual(recommendationList({ ...result, balancedRecommendations: [] }), { balanced: false, cards: [7] })
  assert.deepEqual(recommendationList(), { balanced: false, cards: [] })
})
