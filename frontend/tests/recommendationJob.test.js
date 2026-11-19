import test from 'node:test'
import assert from 'node:assert/strict'
import { ApiError } from '../src/api/apiError.js'
import { runRecommendationJob } from '../src/api/recommendationJob.js'

const noSleep = () => Promise.resolve()
const start = async () => ({ jobId: 'J', status: 'PENDING' })

/** 부를 때마다 다음 응답을 돌려주는 가짜 조회 함수. Error 면 던진다. */
function sequence(...items) {
  let i = 0
  const fn = async () => {
    fn.calls++
    const next = items[Math.min(i++, items.length - 1)]
    if (next instanceof Error) throw next
    return next
  }
  fn.calls = 0
  return fn
}

const network = () => new ApiError({ code: 'NETWORK_ERROR', message: '연결 안 됨', status: 0 })

test('polls until finished and reports every update', async () => {
  const updates = []
  const result = await runRecommendationJob(start, sequence(
    { status: 'RUNNING', progress: { stage: 'ROUTING', routesDone: 2, routesTotal: 8 } },
    { status: 'DONE', finishedAt: 't', result: { recommendations: [1] } },
  ), { onUpdate: (j) => updates.push(j.status), sleep: noSleep })
  assert.deepEqual(result, { recommendations: [1] })
  assert.deepEqual(updates, ['PENDING', 'RUNNING', 'DONE'])
})

test('a job that ends with an error rejects with its code and message', async () => {
  await assert.rejects(
    runRecommendationJob(start, sequence({ status: 'FAILED', finishedAt: 't', error: { code: 'TIMEOUT', message: '5분 초과' } }),
      { sleep: noSleep }),
    (e) => e instanceof ApiError && e.code === 'TIMEOUT' && e.message === '5분 초과',
  )
})

test('retries brief network errors, then gives up after the limit', async () => {
  const flaky = sequence(network(), network(), { status: 'DONE', finishedAt: 't', result: 'R' })
  assert.equal(await runRecommendationJob(start, flaky, { sleep: noSleep, maxNetworkRetries: 3 }), 'R')
  assert.equal(flaky.calls, 3)

  const down = sequence(network())
  await assert.rejects(runRecommendationJob(start, down, { sleep: noSleep, maxNetworkRetries: 2 }),
    (e) => e.code === 'NETWORK_ERROR')
  assert.equal(down.calls, 3)
})

test('other errors (e.g. job not found) are not retried', async () => {
  const gone = sequence(new ApiError({ code: 'RESOURCE_NOT_FOUND', message: '없음', status: 404 }))
  await assert.rejects(runRecommendationJob(start, gone, { sleep: noSleep }), (e) => e.code === 'RESOURCE_NOT_FOUND')
  assert.equal(gone.calls, 1)
})

test('stops polling when cancelled', async () => {
  const token = { cancelled: false }
  const fetchJob = sequence({ status: 'RUNNING' })
  const run = runRecommendationJob(start, async (id) => {
    const job = await fetchJob(id)
    token.cancelled = true
    return job
  }, { sleep: noSleep, token })
  await assert.rejects(run, (e) => e.code === 'CANCELLED')
  assert.equal(fetchJob.calls, 1)
})
