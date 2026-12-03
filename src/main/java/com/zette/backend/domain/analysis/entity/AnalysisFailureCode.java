package com.zette.backend.domain.analysis.entity;

/**
 * 분석 실패 원인. HTTP 오류가 아니라 상태 조회 응답의 {@code failure}에 담긴다.
 * 문구는 DB에 저장하지 않고 코드별로 정한다.
 */
public enum AnalysisFailureCode {

    INVALID_DOCUMENT("분석할 수 없는 문서입니다. 암호 설정이나 파일 형식을 확인해 주세요."),
    DOCUMENT_UNREADABLE("문서를 읽을 수 없습니다. 다른 파일로 다시 업로드해 주세요."),
    OCR_FAILED("문서의 글자를 인식하지 못했습니다."),
    ANALYSIS_FAILED("문서 분석에 실패했습니다."),
    ANALYSIS_TIMED_OUT("분석 시간이 초과되었습니다.");

    private final String message;

    AnalysisFailureCode(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
