package com.zette.backend.global.exception;

/**
 * 공통 오류 응답 본문 {@code { "code": ..., "message": ... }}.
 */
public record ErrorResponse(String code, String message) {

    public static ErrorResponse of(ErrorCode errorCode) {
        return new ErrorResponse(errorCode.code(), errorCode.message());
    }
}
