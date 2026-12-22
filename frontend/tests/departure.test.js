import test from 'node:test'
import assert from 'node:assert/strict'
import { clockLabel, clockText, groupMeetings, homeByOptions, homeText } from '../src/utils/departure.js'

test('출발 · 귀가 시각 표시 (전날 · 다음 날)', () => {
  assert.equal(clockLabel({ time: '17:10', dayOffset: 0 }), '17:10')
  assert.equal(clockLabel({ time: '23:30', dayOffset: -1 }), '전날 23:30')
  assert.equal(clockLabel({ time: '00:40', dayOffset: 1 }), '다음 날 00:40')
  assert.equal(homeText({ homeArrival: { time: '21:50', dayOffset: 0 }, homeBy: '21:30', homeStatus: 'LATE', lateMinutes: 20 }),
    '집 도착 21:50, 마감 21:30보다 20분 늦어요')
  assert.equal(homeText({ homeArrival: { time: '21:40', dayOffset: 0 }, homeStatus: 'NONE' }), '집 도착 21:40')
})

test('귀가 마감 선택지: 48개, 저녁부터', () => {
  const o = homeByOptions()
  assert.equal(o.length, 48)
  assert.equal(o[0], '18:00')
  assert.equal(new Set(o).size, 48)
})

test('내 모임 나눔과 정렬 (FR-015 · FR-016)', () => {
  const list = [
    { shareToken: 'a', timeDate: '2026-12-20', timeStart: '18:00' },
    { shareToken: 'b', timeDate: '2026-12-14', timeStart: '12:00' },
    { shareToken: 'c', timeDate: null },
    { shareToken: 'd', timeDate: '2026-12-15', timeStart: '19:00' },
    { shareToken: 'e', timeDate: '2026-12-20', timeStart: '12:00' },
    { shareToken: 'f', timeDate: '2026-12-10', timeStart: '12:00' },
  ]
  const g = groupMeetings(list, '2026-12-15')
  assert.deepEqual(g.upcoming.map((m) => m.shareToken), ['d', 'e', 'a'])
  assert.deepEqual(g.past.map((m) => m.shareToken), ['b', 'f'])
  assert.deepEqual(g.deciding.map((m) => m.shareToken), ['c'])
})

test('출발 시각을 말로', () => {
  assert.equal(clockText({ time: '17:30', dayOffset: 0 }), '오후 5시 30분')
})
