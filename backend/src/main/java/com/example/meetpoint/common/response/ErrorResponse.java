package com.example.meetpoint.common.response;

import com.example.meetpoint.common.exception.ErrorCode;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 모든 API 오류의 공통 응답 형식.
 *
 * <p>성공 응답은 감싸지 않고 DTO 를 그대로 반환한다(명세서 14장·18장 예시 형식).
 * 이 결정은 docs/stage1-decisions.md D-04 에 기록했다.
 *
 * @param code        오류 코드 (ErrorCode 이름)
 * @param message     사용자에게 보여줄 수 있는 메시지
 * @param status      HTTP 상태 코드
 * @param path        요청 경로 (쿼리 문자열 제외: 좌표 노출 방지, 명세서 15.2)
 * @param requestId   로그 추적용 요청 ID
 * @param timestamp   발생 시각
 * @param fieldErrors 입력 검증 오류 목록 (없으면 빈 목록)
 */
public record ErrorResponse(
        String code,
        String message,
        int status,
        String path,
        String requestId,
        OffsetDateTime timestamp,
        List<FieldError> fieldErrors) {

    public static ErrorResponse of(ErrorCode errorCode, String message, String path, String requestId,
                                   List<FieldError> fieldErrors) {
        return new ErrorResponse(errorCode.name(), message, errorCode.status().value(), path, requestId,
                OffsetDateTime.now(), fieldErrors);
    }

    /** @param field 필드 이름, @param reason 검증 실패 사유 */
    public record FieldError(String field, String reason) {
    }
}
