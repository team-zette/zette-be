package com.zette.backend.domain.checklist.exception;

import com.zette.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** 체크리스트 API의 업무별 오류 코드. */
public enum ChecklistErrorCode implements ErrorCode {

    NO_CONFIRMED_ITEMS(HttpStatus.CONFLICT, "체크리스트로 만들 확정 항목이 없습니다.");

    private final HttpStatus status;
    private final String message;

    ChecklistErrorCode(HttpStatus status, String message) {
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
