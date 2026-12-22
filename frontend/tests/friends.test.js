import assert from 'node:assert/strict'
import test from 'node:test'
import { sortFriends } from '../src/utils/friends.js'

const list = [
  { nickname: '하은', met: 2, lastMet: '2026-12-20' },
  { nickname: '민수', met: 5, lastMet: '2026-11-02' },
  { nickname: '준호', met: 0, lastMet: null },
  { nickname: '지영', met: 5, lastMet: '2026-12-20' },
]
const names = (sort) => sortFriends(list, sort).map((f) => f.nickname).join()

test('친구를 이름순, 최근 만난순, 많이 만난순으로 정렬한다', () => {
  assert.equal(names('name'), '민수,준호,지영,하은')
  assert.equal(names('recent'), '지영,하은,민수,준호')
  assert.equal(names('met'), '민수,지영,하은,준호')
  assert.equal(names('없는 값'), '민수,준호,지영,하은')
  assert.equal(list[0].nickname, '하은') // 원래 목록은 그대로
})
