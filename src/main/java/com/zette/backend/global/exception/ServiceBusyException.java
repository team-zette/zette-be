package com.zette.backend.global.exception;

import java.time.Duration;

/** 혼잡해서 요청을 받을 수 없을 때 던진다. 응답에 {@code Retry-After} 헤더가 붙는다. */
public class ServiceBusyException extends BusinessException {

    private final Duration retryAfter;

    public ServiceBusyException(ErrorCode errorCode, Duration retryAfter) {
        super(errorCode);
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
