package com.zette.backend.global.exception;

import jakarta.servlet.RequestDispatcher;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.webmvc.error.DefaultErrorAttributes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;

/**
 * {@link GlobalExceptionHandler}까지 오지 않은 오류(처리하지 않은 예외, 없는 경로, 지원하지 않는 메서드 등)의
 * Spring Boot 기본 오류 응답을 {@code { code, message }} 형식으로 바꾼다.
 *
 * <p>예외 메시지나 경로, 스택 트레이스는 응답에 넣지 않는다.
 */
@Component
public class ApiErrorAttributes extends DefaultErrorAttributes {

    @Override
    public Map<String, Object> getErrorAttributes(WebRequest webRequest, ErrorAttributeOptions options) {
        HttpStatus status = resolveStatus(webRequest);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("code", codeOf(status));
        attributes.put("message", messageOf(status));
        return attributes;
    }

    private HttpStatus resolveStatus(WebRequest webRequest) {
        Object statusCode = webRequest.getAttribute(RequestDispatcher.ERROR_STATUS_CODE, RequestAttributes.SCOPE_REQUEST);
        if (statusCode instanceof Integer value) {
            HttpStatus status = HttpStatus.resolve(value);
            if (status != null) {
                return status;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private String codeOf(HttpStatus status) {
        CommonErrorCode common = commonCodeOf(status);
        return common != null ? common.code() : status.name();
    }

    private String messageOf(HttpStatus status) {
        CommonErrorCode common = commonCodeOf(status);
        return common != null ? common.message() : CommonErrorCode.INVALID_REQUEST.message();
    }

    private CommonErrorCode commonCodeOf(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> CommonErrorCode.INVALID_REQUEST;
            case UNAUTHORIZED -> CommonErrorCode.UNAUTHENTICATED;
            case NOT_FOUND -> CommonErrorCode.NOT_FOUND;
            default -> status.is5xxServerError() ? CommonErrorCode.INTERNAL_ERROR : null;
        };
    }
}
