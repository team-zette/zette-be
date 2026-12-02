package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.ReuploadGuide;
import io.swagger.v3.oas.annotations.media.Schema;

public record AnalysisFailureResponse(
        @Schema(description = "실패 코드", example = "ANALYSIS_FAILED") AnalysisFailureCode code,
        @Schema(description = "사용자 안내 문구", example = "문서 분석에 실패했습니다.") String message,
        @Schema(description = "재업로드 안내", example = "RETRY_SAME_FILE") ReuploadGuide reuploadGuide) {

    static AnalysisFailureResponse from(AnalysisJob job) {
        AnalysisFailureCode code = job.getFailureCode();
        return code == null ? null : new AnalysisFailureResponse(code, code.message(), job.getReuploadGuide());
    }
}
