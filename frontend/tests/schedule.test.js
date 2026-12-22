import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  addDays, allBlocks, countdown, dateEn, dateLabel, defaultEnd, heatLevel, mergeRanges, pickedRange, timeEn, timeLabel, timeLeft, timeOptions, toMinutes, toTime, todaySeoul, validRange,
} from '../src/utils/schedule.js'

test('시각 ↔ 분 (24:00 포함)', () => {
  assert.equal(toMinutes('18:30'), 1110)
  assert.equal(toMinutes('24:00'), 1440)
  assert.equal(toTime(1110), '18:30')
  assert.equal(toTime(1440), '24:00')
  assert.equal(timeOptions('start').at(-1).value, '23:30')
  assert.equal(timeOptions('end')[0].value, '00:30')
  assert.equal(timeOptions('end').at(-1).value, '24:00')
  assert.equal(timeOptions('start').find((o) => o.value === '18:30').label, '오후 6시 30분')
  assert.equal(defaultEnd('21:00'), '23:00')
  assert.equal(defaultEnd('23:30'), '24:00')
})

test('티켓의 영어 날짜와 시작 시각', () => {
  assert.equal(dateEn('2026-12-26'), 'Sat, Dec 26')
  assert.equal(dateEn('2027-01-01'), 'Fri, Jan 1')
  assert.deepEqual(['00:00', '09:30', '12:00', '12:30', '18:00', '23:30'].map(timeEn),
    ['12 AM', '9:30 AM', '12 PM', '12:30 PM', '6 PM', '11:30 PM'])
})

test('겹치거나 맞닿은 구간은 하나로 (FR-010)', () => {
  assert.deepEqual(mergeRanges([{ start: '19:00', end: '21:00' }, { start: '12:00', end: '14:00' }, { start: '14:00', end: '15:00' }]),
    [{ start: '12:00', end: '15:00' }, { start: '19:00', end: '21:00' }])
  assert.deepEqual(mergeRanges([{ start: '18:00', end: '22:00' }, { start: '19:00', end: '20:00' }]), [{ start: '18:00', end: '22:00' }])
  assert.equal(validRange({ start: '20:00', end: '18:00' }), false)
  assert.equal(validRange({ start: '18:00', end: '24:00' }), true)
})

test('날짜 표시 · 한국 날짜', () => {
  assert.equal(dateLabel('2026-12-19'), '12/19(토)')
  assert.equal(timeLabel({ date: '2026-12-20', start: '18:00', end: '21:00' }), '12/20(일) 18:00 ~ 21:00')
  assert.equal(addDays('2026-12-31', 1), '2027-01-01')
  assert.equal(todaySeoul(new Date('2026-12-15T16:00:00Z')), '2026-12-16')   // 한국은 이미 다음 날
})

test('히트맵 진하기와 확정 범위 고르기 (FR-022)', () => {
  assert.equal(heatLevel(0, 3), 0)
  assert.equal(heatLevel(1, 8), 1)
  assert.equal(heatLevel(3, 3), 4)
  assert.deepEqual(pickedRange({ date: '2026-12-19', start: '20:00' }, { date: '2026-12-19', start: '18:30' }),
    { date: '2026-12-19', start: '18:30', end: '20:30' })
  assert.equal(pickedRange({ date: '2026-12-19', start: '20:00' }, { date: '2026-12-20', start: '18:30' }), null)
})

test('드래그로 칠한 칸 ↔ 구간', async () => {
  const { slotsToRanges, rangesToSlots, slotRows } = await import('../src/utils/schedule.js')
  assert.deepEqual(slotsToRanges([1140, 1080, 1110, 720, 1410]),
    [{ start: '12:00', end: '12:30' }, { start: '18:00', end: '19:30' }, { start: '23:30', end: '24:00' }])
  assert.deepEqual(slotsToRanges([]), [])
  assert.deepEqual(rangesToSlots([{ start: '18:00', end: '19:30' }]), [1080, 1110, 1140])
  assert.deepEqual(slotsToRanges(rangesToSlots([{ start: '09:00', end: '12:00' }, { start: '20:00', end: '24:00' }])),
    [{ start: '09:00', end: '12:00' }, { start: '20:00', end: '24:00' }])
  assert.equal(slotRows(540, 1440).length, 30)
})

import { hourLabel, rangeLabel, topTimeCandidates } from '../src/utils/schedule.js'

test('시각을 말로 (오전 · 오후 · 자정)', () => {
  assert.equal(hourLabel('18:00'), '오후 6시')
  assert.equal(hourLabel('09:30'), '오전 9시 30분')
  assert.equal(hourLabel('12:00'), '낮 12시')
  assert.equal(hourLabel(0), '자정')
  assert.equal(rangeLabel({ start: '18:00', end: '22:00' }), '오후 6시 ~ 10시')
  assert.equal(rangeLabel({ start: '11:00', end: '13:00' }), '오전 11시 ~ 오후 1시')
})

test('후보 시간 3개: 전원 되는 긴 구간이 먼저, 겹치지 않게', () => {
  const people = [{ id: 1 }, { id: 2 }, { id: 3 }]
  const slots = (avail) => avail.map((a, i) => ({ start: toTime(17 * 60 + i * 30), available: a }))
  const schedule = {
    participants: people,
    grid: { days: [
      // 금: 17:00~18:00 셋 다, 그 뒤 둘
      { date: '2026-12-25', slots: slots([[1, 2, 3], [1, 2, 3], [1, 2], [1, 2], [1], []]) },
      // 토: 18:00~20:00 셋 다 (2시간)
      { date: '2026-12-26', slots: slots([[1], [1, 2], [1, 2, 3], [1, 2, 3], [1, 2, 3], [1, 2, 3]]) },
    ] },
  }
  const top = topTimeCandidates(schedule)
  assert.equal(top.length, 2)
  assert.deepEqual(top[0], { date: '2026-12-26', start: '18:00', end: '20:00', count: 3, total: 3, missing: [] })
  assert.deepEqual([top[1].date, top[1].start, top[1].end, top[1].count], ['2026-12-25', '17:00', '18:00', 3])
  assert.deepEqual(topTimeCandidates({ participants: [], grid: { days: [] } }), [])
})

test('약속까지 남은 시간: 날짜는 한국 기준, 남은 시간은 초 단위', () => {
  const at = (iso) => new Date(iso)
  assert.deepEqual(countdown('2026-12-26', '18:00', at('2026-12-22T11:20:48+09:00')), { dday: 'D-4', left: '4일 06:39:12' })
  // 자정 직전 · 직후 (UTC 로는 같은 날)
  assert.equal(countdown('2026-12-26', '18:00', at('2026-12-25T23:59:59+09:00')).dday, 'D-1')
  assert.deepEqual(countdown('2026-12-26', '18:00', at('2026-12-26T00:00:00+09:00')), { dday: 'D-DAY', left: '18:00:00' })
  assert.deepEqual(countdown('2026-12-26', '18:00', at('2026-12-26T18:00:00+09:00')), { dday: 'D-DAY', left: '' })
})

test('모두 되는 칸은 이어진 덩어리로 묶고, 날짜가 바뀌거나 끊기면 나눈다', () => {
  const slot = (...ids) => ({ available: ids })
  const schedule = { participants: [{ id: 1 }, { id: 2 }], grid: { days: [
    { date: 'a', slots: [slot(1), slot(1, 2), slot(1, 2), slot(), slot(1, 2)] },
    { date: 'b', slots: [slot(1, 2)] },
  ] } }
  assert.deepEqual(allBlocks(schedule), [{ date: 'a', from: 1, len: 2 }, { date: 'a', from: 4, len: 1 }, { date: 'b', from: 0, len: 1 }])
  assert.deepEqual(allBlocks({ participants: [], grid: { days: [] } }), [])
})

test('약속까지 남은 시간은 날짜 차이와 이어 센 시간으로 나온다', () => {
  const time = { date: '2026-12-25', start: '18:00', end: '22:00' }
  assert.deepEqual(timeLeft(time, new Date('2026-12-22T15:20:30+09:00')),
    { days: 3, state: 'before', hours: '74', minutes: '39', seconds: '30' })
  assert.equal(timeLeft(time, new Date('2026-12-25T17:59:59+09:00')).state, 'before')
  assert.equal(timeLeft(time, new Date('2026-12-25T18:00:00+09:00')).state, 'now')
  assert.equal(timeLeft(time, new Date('2026-12-25T22:00:00+09:00')).state, 'past')
  assert.equal(timeLeft({ ...time, end: '24:00' }, new Date('2026-12-25T23:59:00+09:00')).state, 'now')
})
