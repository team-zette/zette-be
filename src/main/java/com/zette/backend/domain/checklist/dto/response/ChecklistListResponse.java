package com.zette.backend.domain.checklist.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.service.AnalysisDeadline;
import com.zette.backend.domain.checklist.entity.Checklist;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public record ChecklistListResponse(
        List<Item> items,
        @Schema(description = "페이지 번호 (0부터)", example = "0") int page,
        @Schema(description = "페이지 크기", example = "20") int size,
        @Schema(description = "전체 체크리스트 수", example = "1") long totalElements) {

    @Schema(name = "ChecklistListItem")
    public record Item(
            @Schema(description = "체크리스트 ID", example = "5") Long checklistId,
            @Schema(description = "분석 작업 ID", example = "123") Long jobId,
            @Schema(
                    description = "공고 제목. AI가 찾지 못했으면 null (화면에서는 파일명으로 대신 표시, 문서 목록과 같음)",
                    nullable = true,
                    example = "2026년 청년 월세 지원사업 참여자 모집 공고")
            String title,
            @Schema(description = "원본 파일명", example = "notice.pdf") String fileName,
            @Schema(description = "항목 수 (삭제한 항목 제외)", example = "5") long totalCount,
            @Schema(description = "완료한 항목 수 (삭제한 항목 제외)", example = "2") long completedCount,
            @Schema(
                    description = "마감. 날짜만 있으면 2026-10-20, 시각까지 있으면 2026-10-09T18:00:00+09:00. 없으면 null",
                    nullable = true,
                    example = "2026-10-09T18:00:00+09:00")
            String deadline,
            @Schema(description = "마감에 시각이 있는지. 마감이 없으면 null", nullable = true, example = "true")
            Boolean deadlineHasTime,
            @Schema(
                    description = "일정으로 만든 마감이면 true, AI가 찾은 최종 마감 항목 값이면 false. 마감이 없으면 null",
                    nullable = true,
                    example = "false")
            Boolean deadlineConfirmed,
            @Schema(description = "생성 시각", example = "2026-11-02T10:05:00+09:00") OffsetDateTime createdAt) {

        /** 마감이 없으면 {@code deadline} 관련 값은 모두 null이다. */
        public static Item of(
                Checklist checklist, AnalysisJob job, long totalCount, long completedCount, AnalysisDeadline deadline) {
            return new Item(
                    checklist.getId(),
                    checklist.getJobId(),
                    job.getTitle(),
                    job.getFileName(),
                    totalCount,
                    completedCount,
                    deadline == null ? null : deadline.apiValue(),
                    deadline == null ? null : deadline.hasTime(),
                    deadline == null ? null : deadline.confirmed(),
                    ApiDateTime.from(checklist.getCreatedAt()));
        }
    }
}
