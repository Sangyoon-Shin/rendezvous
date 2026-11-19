import test from 'node:test'
import assert from 'node:assert/strict'
import { readEvaluationFiles, summarizeEvaluations } from '../src/evaluation/evaluationSummary.js'

function record(groupId, purpose = 'YES', midpoint = 'NO') {
  return {
    schemaVersion: 1, groupId, status: 'COMPLETE',
    results: [
      { resultNumber: 1, method: 'MIDPOINT', choice: midpoint, transitProvider: 'kakao' },
      { resultNumber: 2, method: 'PURPOSE_FIT', choice: purpose, transitProvider: 'kakao' },
    ],
  }
}

function file(name, contents) {
  return { name, text: async () => typeof contents === 'string' ? contents : JSON.stringify(contents) }
}

async function summarize(...files) {
  return summarizeEvaluations(await readEvaluationFiles(files))
}

test('uses method codes across swapped display order and counts no-candidate answers as no', async () => {
  const first = record('E01')
  const second = record('E02', 'NO', 'YES')
  second.results.reverse().forEach((row, index) => { row.resultNumber = index + 1 })
  second.results[0].rejectReason = 'NO_CANDIDATE'
  const third = record('E03', 'YES', 'YES')
  const result = await summarize(file('1.json', first), file('2.json', second), file('3.json', third))
  assert.equal(result.eligibleGroups, 3)
  assert.deepEqual(result.methods, {
    PURPOSE_FIT: { yes: 2, rate: 200 / 3 },
    MIDPOINT: { yes: 2, rate: 200 / 3 },
  })
  assert.equal(result.difference, 0)
  assert.equal(result.goalMet, false)
})

test('excludes malformed, technical, unanswered and estimated records with separate counts', async () => {
  const failed = record('E02')
  failed.status = 'TECHNICAL_FAILURE'
  failed.results[0] = { method: 'MIDPOINT', errorCode: 'API_TIMEOUT', transitProvider: null }
  const unanswered = record('E03', 'NO_CONSENSUS')
  unanswered.status = 'UNANSWERED'
  const estimated = record('E04')
  estimated.results[1].transitProvider = 'estimate'
  const result = await summarize(
    file('good.json', record('E01')), file('failed.json', failed), file('unanswered.json', unanswered),
    file('estimated.json', estimated), file('bad.json', '{'), file('wrong-type.json', { cases: [] }),
    file('inconsistent.json', record('E05', 'NO_CONSENSUS')),
    { name: 'unreadable.json', text: async () => { throw new Error('Unreadable') } },
  )
  assert.equal(result.eligibleGroups, 1)
  assert.deepEqual(result.excluded, {
    invalidFiles: 4, duplicateFiles: 0, conflictingGroups: 0, technicalFailure: 1, unanswered: 1, estimated: 1,
  })
  assert.equal(result.difference, 100)
})

test('deduplicates equivalent responses and excludes conflicts regardless of file order', async () => {
  const original = record('E01')
  const copy = record('e01')
  copy.results.reverse()
  const left = file('left.json', record('E02'))
  const right = file('right.json', record('E02', 'NO'))
  for (const conflicts of [[left, right], [right, left]]) {
    const result = await summarize(file('original.json', original), file('copy.json', copy), ...conflicts)
    assert.equal(result.eligibleGroups, 1)
    assert.equal(result.excluded.duplicateFiles, 1)
    assert.equal(result.excluded.conflictingGroups, 1)
    assert.equal(result.methods.PURPOSE_FIT.yes, 1)
  }
})

test('uses the unrounded 80 percent threshold and handles an empty sample', async () => {
  const empty = await summarize()
  assert.equal(empty.methods.MIDPOINT.rate, null)
  assert.equal(empty.goalMet, null)
  const files = Array.from({ length: 10 }, (_, i) => {
    const id = 'E' + String(i + 1).padStart(2, '0')
    return file(id + '.json', record(id, i < 8 ? 'YES' : 'NO', i < 5 ? 'YES' : 'NO'))
  })
  const result = await summarize(...files)
  assert.equal(result.methods.PURPOSE_FIT.rate, 80)
  assert.equal(result.methods.MIDPOINT.rate, 50)
  assert.equal(result.difference, 30)
  assert.equal(result.goalMet, true)
})

