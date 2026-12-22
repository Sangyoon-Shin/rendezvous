import assert from 'node:assert/strict'
import test from 'node:test'
import { groupArrivals, metersBetween, shiftPath, splitArrival } from '../src/components/prototype/routeLines.js'

const at = (lat, lng) => ({ lat, lng })
const far = at(37.5, 127)
const line1 = at(37.570429, 126.992095)
const line3 = at(37.571537, 126.991837)
const goal = at(37.5712, 126.9885)

test('마지막 도보만 떼고, 걷기만 하는 경로는 그대로 둔다', () => {
  const ride = { mode: 'SUBWAY', points: [far, line1] }
  const walk = { mode: 'WALKING', points: [line1, goal] }
  assert.deepEqual(splitArrival([ride, walk]), { legs: [ride], end: line1, walk: [line1, goal] })
  assert.deepEqual(splitArrival([ride]), { legs: [ride], end: line1, walk: [] })
  assert.deepEqual(splitArrival([walk]), { legs: [walk], end: null, walk: [] })
})

test('같은 역에 내린 사람의 걷는 길은 하나로 합친다', () => {
  const groups = groupArrivals([
    { nickname: '가', end: line1, walk: [] },
    { nickname: '나', end: line1, walk: [line1, at(37.5708, 126.99), goal] },
    { nickname: '다', end: line3, walk: [line3, goal] },
  ], goal)
  assert.deepEqual(groups.map((g) => g.nicknames), [['가', '나'], ['다']])
  assert.equal(groups[0].walk.length, 3)
})

test('역이 곧 만날 곳이면 걷는 길이 없다', () => {
  assert.deepEqual(groupArrivals([{ nickname: '가', end: goal, walk: [] }], goal)[0].walk, [])
})

test('비켜 그린 선도 끝은 역 자리에 정확히 닿는다', () => {
  const path = shiftPath([far, line1], 20, 50, { end: true })
  assert.deepEqual(path.at(-1), line1)
  assert.ok(metersBetween(path[0], far) > 20)
  assert.ok(Math.abs(metersBetween(path.at(-2), line1) - 50) < 30)
  assert.deepEqual(shiftPath([far, line1], 20, 50, { start: true })[0], far)
})
