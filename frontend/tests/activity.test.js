import test from 'node:test'
import assert from 'node:assert/strict'
import { activityLevel } from '../src/components/prototype/activity.js'

test('상권 활성도: 경계값마다 5단계로 나뉜다', () => {
  const levels = [1, 5, 6, 15, 16, 35, 36, 65, 66, 100].map((t) => activityLevel(t).level)
  assert.deepEqual(levels, [5, 5, 4, 4, 3, 3, 2, 2, 1, 1])
})

test('상권 활성도: 값이 없으면 보이지 않는다', () => {
  assert.equal(activityLevel(null), null)
  assert.equal(activityLevel(undefined), null)
})
