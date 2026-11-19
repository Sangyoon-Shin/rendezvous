import { ApiError } from './apiError.js'

/**
 * 추천 작업을 시작하고 끝날 때까지 1초마다 진행을 조회한다 (명세서 14장 "1초 간격 조회").
 *
 * @param {() => Promise<{jobId}>} start            작업 시작 함수
 * @param {(jobId) => Promise<object>} fetchJob      작업 조회 함수
 * @param {object} options
 * @param {(job) => void} [options.onUpdate]         조회할 때마다 호출 (진행 표시용)
 * @param {{cancelled: boolean}} [options.token]     cancelled 가 true 가 되면 조회를 멈춘다
 * @param {number} [options.intervalMs]
 * @param {number} [options.maxNetworkRetries]       조회 중 일시적인 연결 오류를 몇 번까지 다시 시도할지
 * @param {(ms) => Promise<void>} [options.sleep]
 * @returns {Promise<object>} 끝난 작업의 result. 작업이 오류로 끝나면 ApiError 로 거절
 */
export async function runRecommendationJob(start, fetchJob, options = {}) {
  const {
    onUpdate = () => {},
    token = { cancelled: false },
    intervalMs = 1000,
    maxNetworkRetries = 3,
    sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms)),
  } = options
  const started = await start()
  onUpdate(started)
  let failures = 0
  for (;;) {
    await sleep(intervalMs)
    if (token.cancelled) throw new ApiError({ code: 'CANCELLED', message: '새 요청으로 바뀌었어요.', status: 0 })
    let job
    try {
      job = await fetchJob(started.jobId)
      failures = 0
    } catch (e) {
      const transient = e instanceof ApiError && (e.code === 'NETWORK_ERROR' || e.code === 'TIMEOUT')
      if (transient && ++failures <= maxNetworkRetries) continue
      throw e
    }
    onUpdate(job)
    if (job.finishedAt) {
      if (job.error) {
        throw new ApiError({ code: job.error.code, message: job.error.message, status: 0, body: job })
      }
      return job.result
    }
  }
}
