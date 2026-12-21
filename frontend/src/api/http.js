import axios from 'axios'
import { env } from '@/config/env'
import { ApiError } from './apiError'

export { ApiError }

/**
 * 공통 HTTP 클라이언트.
 * 백엔드 오류 응답(ErrorResponse: code, message, status, path, requestId, fieldErrors)을
 * ApiError 하나로 정규화해서 화면이 같은 방식으로 처리할 수 있게 한다.
 */
export const http = axios.create({
  baseURL: env.apiBaseUrl,
  timeout: env.apiTimeoutMs,
  headers: { 'Content-Type': 'application/json' },
})

// 후속 단계: 주최자·참여자 토큰(Authorization: Bearer), 공유 토큰(X-Share-Token) 헤더를
// 여기 요청 인터셉터에서 붙인다 (명세서 15.1). 토큰 저장 방식이 정해지기 전이라 지금은 비워 둔다.

http.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response) {
      const body = error.response.data || {}
      return Promise.reject(
        new ApiError({
          code: body.code || 'HTTP_' + error.response.status,
          message: body.message || '요청을 처리하지 못했어요.',
          status: error.response.status,
          requestId: body.requestId || error.response.headers['x-request-id'],
          fieldErrors: body.fieldErrors || [],
          body,
        }),
      )
    }
    if (error.code === 'ECONNABORTED') {
      return Promise.reject(new ApiError({ code: 'TIMEOUT', message: '서버 응답이 늦어지고 있어요. 잠시 뒤 다시 시도해 주세요.', status: 0 }))
    }
    return Promise.reject(
      new ApiError({ code: 'NETWORK_ERROR', message: '서버에 연결하지 못했어요. 인터넷 연결을 확인해 주세요.', status: 0 }),
    )
  },
)
