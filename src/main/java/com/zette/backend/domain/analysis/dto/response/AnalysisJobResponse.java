package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record AnalysisJobResponse(
        @Schema(description = "분석 작업 ID", example = "123") Long jobId,
        @Schema(description = "작업 상태", example = "PROCESSING") AnalysisJobStatus status,
        @Schema(
                description = "분석 중(PROCESSING)일 때의 단계. QUEUED: 순서 기다리는 중, ANALYZING: 분석 중. "
                        + "분석 중이 아니면 null",
                nullable = true,
                example = "ANALYZING")
        AnalysisProcessingStage processingStage,
        @Schema(description = "원본 파일명", example = "sample-notice.pdf") String fileName,
        @Schema(
                description = "공고 제목. AI가 찾지 못했거나 분석 전이면 null (화면에서는 파일명으로 대신 표시)",
                nullable = true,
                example = "2026년 청년 월세 지원사업 참여자 모집 공고")
        String title,
        @Schema(description = "접수 시각", example = "2026-11-02T10:00:00+09:00") OffsetDateTime createdAt,
        @Schema(description = "종료 시각. 처리 중이면 null", nullable = true, example = "2026-11-02T10:01:12+09:00")
        OffsetDateTime completedAt,
        @Schema(description = "실패 정보. 실패·시간초과가 아니면 null", nullable = true) AnalysisFailureResponse failure) {

    /** @param hasRunningAttempt 실행 중(RUNNING)인 시도가 있는지 */
    public static AnalysisJobResponse from(AnalysisJob job, boolean hasRunningAttempt) {
        return new AnalysisJobResponse(
                job.getId(),
                job.getStatus(),
                AnalysisProcessingStage.of(job, hasRunningAttempt),
                job.getFileName(),
                job.getTitle(),
                ApiDateTime.from(job.getCreatedAt()),
                ApiDateTime.from(job.getCompletedAt()),
                AnalysisFailureResponse.from(job));
    }
}
