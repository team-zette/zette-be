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
        @Schema(
                description = "공고 제목. AI가 찾지 못했으면 null (화면에서는 파일명으로 대신 표시)",
                nullable = true,
                example = "2026년 청년 월세 지원사업 참여자 모집 공고")
        String title,
        @Schema(description = "분석 완료 시각", example = "2026-11-02T10:01:00+09:00") OffsetDateTime completedAt,
        @Schema(description = "문서 통계") DocumentStatistics documentStatistics,
        @Schema(description = "결과 필드 6개") Fields fields) {

    public static AnalysisResultResponse of(AnalysisJob job, Fields fields) {
        return new AnalysisResultResponse(
                job.getId(),
                job.getFileName(),
                job.getTitle(),
                ApiDateTime.from(job.getCompletedAt()),
                new DocumentStatistics(
                        job.getPageCount(), job.getTableCount(), job.getParagraphCount(), job.getOcrPageCount()),
                fields);
    }

    /** 문서 통계. 셀 수 없는 파일 형식이거나 통계를 받지 못했으면 값이 null이다. */
    @Schema(name = "AnalysisDocumentStatistics")
    public record DocumentStatistics(
            @Schema(description = "페이지 수", nullable = true, example = "5") Integer pageCount,
            @Schema(description = "인식한 표 개수", nullable = true, example = "2") Integer tableCount,
            @Schema(description = "분석한 문단 수", nullable = true, example = "70") Integer paragraphCount,
            @Schema(description = "OCR 처리한 페이지 수", nullable = true, example = "0") Integer ocrPageCount) {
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
