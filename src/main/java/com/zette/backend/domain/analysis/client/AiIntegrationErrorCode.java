package com.zette.backend.domain.analysis.client;

/** AI가 실패 JSON으로 알려 준 오류가 아니라, 백엔드와 AI 사이에서 생긴 오류. 시도 기록에만 저장한다. */
public enum AiIntegrationErrorCode {
    /** 마감까지 응답이 오지 않음 */
    CALL_TIMEOUT,
    /** 서버 종료 등으로 호출이 중단됨 */
    CALL_INTERRUPTED,
    /** 그 밖의 호출 실패 (AI 서버 5xx, 연결 실패 등) */
    CALL_FAILED,
    /** AI 서버가 HTTP 400으로 요청을 거부함 (확장자와 실제 파일 형식이 다름 등) */
    REQUEST_REJECTED,
    /** 응답에 필요한 값이 없거나 형식이 다름 */
    INVALID_RESPONSE,
    /** 응답의 작업·시도 ID가 보낸 값과 다름 */
    REQUEST_CONTEXT_MISMATCH,
    /** 결과를 DB에 저장하지 못함 */
    RESULT_SAVE_FAILED
}
