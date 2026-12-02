package com.zette.backend.global.exception;

/**
 * 서비스에서 던지는 업무 예외. {@link GlobalExceptionHandler}가 {@code { code, message }} 응답으로 바꾼다.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.message());
    }

    /** 같은 코드에서 상황에 맞는 안내 문구가 필요할 때 사용한다. */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
