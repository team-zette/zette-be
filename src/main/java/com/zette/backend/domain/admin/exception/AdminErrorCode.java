package com.zette.backend.domain.admin.exception;

import com.zette.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AdminErrorCode implements ErrorCode {

    STATISTICS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "통계를 조회할 수 없습니다. 잠시 후 다시 시도해 주세요."),
    LAST_ADMIN_CANNOT_BE_SUSPENDED(HttpStatus.CONFLICT, "활성 관리자는 최소 1명 이상 유지해야 합니다.");

    private final HttpStatus status;
    private final String message;

    AdminErrorCode(HttpStatus status, String message) {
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
