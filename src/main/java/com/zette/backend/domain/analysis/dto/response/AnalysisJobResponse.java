package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record AnalysisJobResponse(
        @Schema(description = "분석 작업 ID", example = "123") Long jobId,
        @Schema(description = "작업 상태", example = "PROCESSING") AnalysisJobStatus status,
        @Schema(description = "원본 파일명", example = "sample-notice.pdf") String fileName,
        @Schema(description = "접수 시각", example = "2026-11-02T10:00:00+09:00") OffsetDateTime createdAt,
        @Schema(description = "종료 시각. 처리 중이면 null", nullable = true, example = "2026-11-02T10:01:12+09:00")
        OffsetDateTime completedAt,
        @Schema(description = "실패 정보. 실패·시간초과가 아니면 null", nullable = true) AnalysisFailureResponse failure) {

    public static AnalysisJobResponse from(AnalysisJob job) {
        return new AnalysisJobResponse(
                job.getId(),
                job.getStatus(),
                job.getFileName(),
                ApiDateTime.from(job.getCreatedAt()),
                ApiDateTime.from(job.getCompletedAt()),
                AnalysisFailureResponse.from(job));
    }
}
