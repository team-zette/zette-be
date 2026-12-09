package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisFieldType;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record AnalysisResultResponse(
        @Schema(description = "분석 작업 ID", example = "123") Long jobId,
        @Schema(description = "원본 파일명", example = "notice.pdf") String fileName,
        @Schema(description = "분석 완료 시각", example = "2026-11-02T10:01:00+09:00") OffsetDateTime completedAt,
        @Schema(description = "결과 필드 6개") Fields fields) {

    public static AnalysisResultResponse of(AnalysisJob job, Fields fields) {
        return new AnalysisResultResponse(
                job.getId(), job.getFileName(), ApiDateTime.from(job.getCompletedAt()), fields);
    }

    /** 필드마다 정렬 순서대로 담는다. 항목이 없는 필드도 빈 배열로 내려준다. */
    public record Fields(
            @Schema(description = "신청 조건") List<AnalysisItemResponse> eligibilityConditions,
            @Schema(description = "기간") List<AnalysisItemResponse> periods,
            @Schema(description = "최종 마감일") List<AnalysisItemResponse> finalDeadlines,
            @Schema(description = "제출 서류") List<AnalysisItemResponse> requiredDocuments,
            @Schema(description = "신청 방법") List<AnalysisItemResponse> applicationMethods,
            @Schema(description = "해야 할 일") List<AnalysisItemResponse> requiredActions) {

        public static Fields of(Map<AnalysisFieldType, List<AnalysisItemResponse>> itemsByField) {
            return new Fields(
                    itemsByField.getOrDefault(AnalysisFieldType.ELIGIBILITY_CONDITION, List.of()),
                    itemsByField.getOrDefault(AnalysisFieldType.PERIOD, List.of()),
                    itemsByField.getOrDefault(AnalysisFieldType.FINAL_DEADLINE, List.of()),
                    itemsByField.getOrDefault(AnalysisFieldType.REQUIRED_DOCUMENT, List.of()),
                    itemsByField.getOrDefault(AnalysisFieldType.APPLICATION_METHOD, List.of()),
                    itemsByField.getOrDefault(AnalysisFieldType.REQUIRED_ACTION, List.of()));
        }
    }
}
