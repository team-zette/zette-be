package com.zette.backend.global.exception;

import org.springframework.http.HttpStatus;

/**
 * 프론트에 내려가는 오류 코드. 공통 코드는 {@link CommonErrorCode}, 업무별 코드는 각 도메인의 enum이 구현한다.
 */
public interface ErrorCode {

    HttpStatus status();

    String code();

    String message();
}
