import { http, ApiError } from './http'

/**
 * GET /api/health
 * DB 가 DOWN 이면 백엔드는 503 과 함께 상태 본문을 보낸다. 이 경우에도 본문을 그대로 돌려준다.
 */
export async function fetchHealth() {
  try {
    const { data } = await http.get('/api/health')
    return data
  } catch (e) {
    if (e instanceof ApiError && e.status === 503 && e.body?.status) {
      return e.body
    }
    throw e
  }
}
