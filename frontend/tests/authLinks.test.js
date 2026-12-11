import { test } from 'node:test'
import assert from 'node:assert/strict'
import { internalPath, loginNotice, loginUrl } from '../src/config/authLinks.js'

test('로그인 뒤 돌아갈 곳은 랑데부 안의 경로만 (001-member FR-024)', () => {
  assert.equal(internalPath('/m/abc'), '/m/abc')
  assert.equal(internalPath('https://evil.com'), '/')
  assert.equal(internalPath('//evil.com'), '/')
  assert.equal(internalPath('/\\evil.com'), '/')
  assert.equal(internalPath(undefined), '/')
})

test('카카오 로그인 주소에 돌아갈 경로를 붙인다', () => {
  assert.equal(loginUrl('/meetings/new'), '/oauth2/authorization/kakao?redirect=%2Fmeetings%2Fnew')
  assert.equal(loginUrl('//evil.com'), '/oauth2/authorization/kakao?redirect=%2F')
})

test('로그인 결과 안내', () => {
  assert.match(loginNotice('cancelled'), /취소/)
  assert.match(loginNotice('failed'), /실패/)
  assert.equal(loginNotice(undefined), null)
})
