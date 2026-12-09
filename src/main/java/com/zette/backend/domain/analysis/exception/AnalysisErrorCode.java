package com.zette.backend.domain.analysis.exception;

import com.zette.backend.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 문서 분석 API의 업무별 오류 코드. 25MB 초과는 컨트롤러 전에 걸리므로 {@code CommonErrorCode.FILE_TOO_LARGE}를 쓴다.
 */
public enum AnalysisErrorCode implements ErrorCode {

    FILE_REQUIRED(HttpStatus.BAD_REQUEST, "업로드할 파일을 선택해 주세요."),
    MULTIPLE_FILES_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "파일은 1개만 업로드할 수 있습니다."),
    FILENAME_REQUIRED(HttpStatus.BAD_REQUEST, "파일 이름을 확인해 주세요."),
    UNSUPPORTED_FILE_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "PDF, HWP, DOCX, JPG, PNG 파일만 업로드할 수 있습니다."),
    ANALYSIS_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "분석 요청이 많습니다. 잠시 후 다시 시도해 주세요."),
    RESULT_NOT_READY(HttpStatus.CONFLICT, "분석이 완료된 문서만 결과를 볼 수 있습니다."),
    ANALYSIS_IN_PROGRESS(HttpStatus.CONFLICT, "분석 중인 문서는 삭제할 수 없습니다. 분석이 끝난 뒤 다시 시도해 주세요."),
    ITEM_HAS_NO_VALUE(HttpStatus.CONFLICT, "문서에서 찾지 못한 항목은 값을 입력한 뒤 확정해 주세요.");

    private final HttpStatus status;
    private final String message;

    AnalysisErrorCode(HttpStatus status, String message) {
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
