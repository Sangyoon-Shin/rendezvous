/**
 * 화면에서 다루는 오류 하나의 모양 (백엔드 ErrorResponse: code, message, status, requestId, fieldErrors).
 * 다른 모듈에 의존하지 않아 node 테스트에서도 바로 불러올 수 있다.
 */
export class ApiError extends Error {
  constructor({ code, message, status, requestId, fieldErrors = [], body = null }) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
    this.requestId = requestId
    this.fieldErrors = fieldErrors
    this.body = body // 오류 응답 본문 (예: Health DOWN 503 응답)
  }
}
