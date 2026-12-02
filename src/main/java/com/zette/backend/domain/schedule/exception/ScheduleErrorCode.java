package com.zette.backend.domain.schedule.exception;

import com.zette.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 일정 API의 업무별 오류 코드. 공통 코드(400/401/404/500)는 {@code CommonErrorCode}를 쓴다.
 */
public enum ScheduleErrorCode implements ErrorCode {

    NO_CONFIRMED_ITEMS(HttpStatus.CONFLICT, "일정으로 만들 확정 항목이 없습니다.");

    private final HttpStatus status;
    private final String message;

    ScheduleErrorCode(HttpStatus status, String message) {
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
