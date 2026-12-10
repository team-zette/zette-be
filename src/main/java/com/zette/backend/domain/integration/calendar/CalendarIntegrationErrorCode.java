package com.zette.backend.domain.integration.calendar;

import com.zette.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum CalendarIntegrationErrorCode implements ErrorCode {
    REAUTH_REQUIRED(HttpStatus.CONFLICT, "Google Calendar 재인증이 필요합니다."),
    NO_FIXED_DATE(HttpStatus.CONFLICT, "고정된 날짜가 없는 일정은 등록할 수 없습니다."),
    EXTERNAL_SERVICE_ERROR(HttpStatus.BAD_GATEWAY, "Google Calendar 처리에 실패했습니다."),
    INTEGRATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Google Calendar 연동을 사용할 수 없습니다.");

    private final HttpStatus status;
    private final String message;

    CalendarIntegrationErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }
}
