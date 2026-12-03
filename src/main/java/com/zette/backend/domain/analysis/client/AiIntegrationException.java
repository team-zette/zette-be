package com.zette.backend.domain.analysis.client;

/** 문서 내용이나 파일명이 로그에 남지 않도록 메시지에는 오류 코드만 담는다. */
public class AiIntegrationException extends RuntimeException {

    private final AiIntegrationErrorCode errorCode;

    public AiIntegrationException(AiIntegrationErrorCode errorCode) {
        super(errorCode.name());
        this.errorCode = errorCode;
    }

    public AiIntegrationErrorCode errorCode() {
        return errorCode;
    }
}
