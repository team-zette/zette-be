package com.zette.backend.global.exception;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 컨트롤러에서 올라온 예외를 공통 오류 응답으로 바꾼다.
 *
 * <p>여기서 처리하지 않은 예외(예상하지 못한 오류, 없는 경로 등)는 {@link ApiErrorAttributes}가
 * 같은 {@code { code, message }} 형식으로 바꾼다. {@code ApiErrorAttributes}는 컨트롤러 밖(필터, 없는 경로)의 오류까지
 * 처리하므로, 여기에 모든 예외를 잡는 {@code Exception} 처리기를 따로 두지 않는다.
 * (두면 나중에 다른 {@code @RestControllerAdvice}를 추가했을 때 그쪽 처리를 가로챌 수도 있다.)
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException exception) {
        ErrorCode errorCode = exception.errorCode();
        return ResponseEntity.status(errorCode.status())
                .body(new ErrorResponse(errorCode.code(), exception.getMessage()));
    }

    @ExceptionHandler(ServiceBusyException.class)
    public ResponseEntity<ErrorResponse> handleServiceBusyException(ServiceBusyException exception) {
        return ResponseEntity.status(exception.errorCode().status())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(exception.retryAfter().toSeconds()))
                .body(ErrorResponse.of(exception.errorCode()));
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

    /** 업로드 크기 제한({@code spring.servlet.multipart})은 컨트롤러에 들어오기 전에 걸린다. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSizeExceeded() {
        return error(CommonErrorCode.FILE_TOO_LARGE);
    }

    private ResponseEntity<ErrorResponse> error(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.status()).body(ErrorResponse.of(errorCode));
    }
}
