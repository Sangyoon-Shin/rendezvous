import assert from 'node:assert/strict'
import test from 'node:test'
import { linesOf, stationText } from '../src/utils/stationLines.js'

const stations = [
  { name: '홍대입구', lines: ['2호선', '공항철도'], lat: 37.557, lng: 126.924 },
  { name: '신촌', lines: ['2호선'], lat: 37.5552, lng: 126.9369 },
  { name: '신촌', lines: ['경의중앙선'], lat: 37.5598, lng: 126.9424 },
  { name: '잠실(송파구청)', lines: ['2호선', '8호선'], lat: 37.513, lng: 127.1 },
  { name: '서울', lines: ['1호선'], lat: 37.5547, lng: 126.9707 },
]

test('역 이름에서 근처를 떼고 노선을 찾는다', () => {
  assert.equal(stationText('홍대입구역 근처'), '홍대입구역')
  assert.deepEqual(linesOf(stations, '홍대입구역 근처'), ['2호선', '공항철도'])
  assert.deepEqual(linesOf(stations, '서울역 근처'), ['1호선'])
  assert.deepEqual(linesOf(stations, '잠실역 근처'), ['2호선', '8호선'])
})

test('이름이 같은 역은 좌표로 고르고, 모르면 비운다', () => {
  assert.deepEqual(linesOf(stations, '신촌역', { lat: 37.56, lng: 126.942 }), ['경의중앙선'])
  assert.deepEqual(linesOf(stations, '신촌역'), [])
})

test('역이 아닌 출발지는 노선이 없다', () => {
  assert.deepEqual(linesOf(stations, '테헤란로 212'), [])
})
