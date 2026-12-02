package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.Page;

public record AnalysisJobListResponse(
        List<Item> items,
        @Schema(description = "페이지 번호 (0부터)", example = "0") int page,
        @Schema(description = "페이지 크기", example = "20") int size,
        @Schema(description = "전체 작업 수", example = "1") long totalElements) {

    public static AnalysisJobListResponse from(Page<AnalysisJob> jobs) {
        return new AnalysisJobListResponse(
                jobs.map(Item::from).getContent(), jobs.getNumber(), jobs.getSize(), jobs.getTotalElements());
    }

    @Schema(name = "AnalysisJobListItem")
    public record Item(
            @Schema(description = "분석 작업 ID", example = "123") Long jobId,
            @Schema(description = "원본 파일명", example = "sample-notice.pdf") String fileName,
            @Schema(description = "작업 상태", example = "SUCCEEDED") AnalysisJobStatus status,
            @Schema(description = "접수 시각", example = "2026-11-02T10:00:00+09:00") OffsetDateTime createdAt,
            @Schema(description = "종료 시각. 처리 중이면 null", nullable = true) OffsetDateTime completedAt) {

        static Item from(AnalysisJob job) {
            return new Item(
                    job.getId(),
                    job.getFileName(),
                    job.getStatus(),
                    ApiDateTime.from(job.getCreatedAt()),
                    ApiDateTime.from(job.getCompletedAt()));
        }
    }
}
