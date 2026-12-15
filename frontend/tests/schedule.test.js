import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  addDays, dateLabel, heatLevel, mergeRanges, pickedRange, timeLabel, timeOptions, toMinutes, toTime, todaySeoul, validRange,
} from '../src/utils/schedule.js'

test('시각 ↔ 분 (24:00 포함)', () => {
  assert.equal(toMinutes('18:30'), 1110)
  assert.equal(toMinutes('24:00'), 1440)
  assert.equal(toTime(1110), '18:30')
  assert.equal(toTime(1440), '24:00')
  assert.equal(timeOptions('start').at(-1).value, '23:30')
  assert.equal(timeOptions('end')[0].value, '00:30')
  assert.equal(timeOptions('end').at(-1).value, '24:00')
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
