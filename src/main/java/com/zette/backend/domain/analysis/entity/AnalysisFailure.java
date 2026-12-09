package com.zette.backend.domain.analysis.entity;

import com.zette.backend.domain.analysis.client.AiIntegrationErrorCode;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.AiError;

/**
 * 실패한 분석을 저장할 값. AI의 진단은 시도에, 사용자에게 보여 줄 코드는 작업에 저장한다.
 * AI의 진단 메시지는 원문이 섞일 수 있어 저장하지 않는다.
 */
public record AnalysisFailure(
        AnalysisFailureCode failureCode,
        ReuploadGuide reuploadGuide,
        String aiErrorCode,
        String integrationErrorCode,
        Boolean retryable,
        Boolean requiresReupload,
        String failedStage) {

    /** AI가 실패 JSON으로 알려 준 오류. */
    public static AnalysisFailure fromAi(AiError error) {
        AnalysisFailureCode failureCode = switch (error.category() == null ? "" : error.category()) {
            case "input_validation" -> AnalysisFailureCode.INVALID_DOCUMENT;
            case "parsing" -> AnalysisFailureCode.DOCUMENT_UNREADABLE;
            case "ocr" -> AnalysisFailureCode.OCR_FAILED;
            case "timeout" -> AnalysisFailureCode.ANALYSIS_TIMED_OUT;
            default -> AnalysisFailureCode.ANALYSIS_FAILED;
        };
        return new AnalysisFailure(
                failureCode,
                Boolean.TRUE.equals(error.requiresReupload())
                        ? ReuploadGuide.USE_DIFFERENT_FILE
                        : ReuploadGuide.RETRY_SAME_FILE,
                error.code(),
                null,
                error.retryable(),
                error.requiresReupload(),
                error.failedStage());
    }

    /** 응답을 받지 못했거나, 받은 응답을 쓸 수 없는 오류. */
    public static AnalysisFailure fromIntegration(AiIntegrationErrorCode code) {
        if (code == AiIntegrationErrorCode.REQUEST_REJECTED) {
            // 업로드 검사는 확장자만 보므로, 확장자와 실제 형식이 다른 파일은 AI 서버에서 거절된다.
            return new AnalysisFailure(
                    AnalysisFailureCode.INVALID_DOCUMENT,
                    ReuploadGuide.USE_DIFFERENT_FILE,
                    null,
                    code.name(),
                    false,
                    true,
                    null);
        }
        return new AnalysisFailure(
                AnalysisFailureCode.ANALYSIS_FAILED,
                ReuploadGuide.RETRY_SAME_FILE,
                null,
                code.name(),
                null,
                null,
                null);
    }
}
