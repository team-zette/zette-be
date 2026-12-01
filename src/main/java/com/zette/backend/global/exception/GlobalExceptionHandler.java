package com.zette.backend.global.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 컨트롤러에서 올라온 예외를 공통 오류 응답으로 바꾼다.
 *
 * <p>여기서 처리하지 않은 예외(예상하지 못한 오류, 없는 경로 등)는 {@link ApiErrorAttributes}가
 * 같은 {@code { code, message }} 형식으로 바꾼다. 모든 예외를 잡는 {@code Exception} 처리기를 두지 않는 이유는,
 * 도메인별 처리기(예: {@code ScheduleExceptionHandler})보다 먼저 선택되어 그 처리를 가로챌 수 있기 때문이다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException exception) {
        ErrorCode errorCode = exception.errorCode();
        return ResponseEntity.status(errorCode.status())
                .body(new ErrorResponse(errorCode.code(), exception.getMessage()));
    }

    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            HandlerMethodValidationException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class
    })
    public ResponseEntity<ErrorResponse> handleInvalidRequest() {
        return error(CommonErrorCode.INVALID_REQUEST);
    }

    private ResponseEntity<ErrorResponse> error(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.status()).body(ErrorResponse.of(errorCode));
    }
}
