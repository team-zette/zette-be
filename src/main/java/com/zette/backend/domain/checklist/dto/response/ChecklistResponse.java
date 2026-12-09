package com.zette.backend.domain.checklist.dto.response;

import com.zette.backend.domain.analysis.service.AnalysisDeadline;
import com.zette.backend.domain.checklist.entity.Checklist;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public record ChecklistResponse(
        @Schema(description = "체크리스트 ID", example = "5") Long checklistId,
        @Schema(description = "분석 작업 ID", example = "123") Long jobId,
        @Schema(description = "체크리스트 제목. 지금은 분석한 파일명", example = "notice.pdf") String title,
        @Schema(description = "항목. 서류 → 할 일 순서이며 삭제한 항목은 빠진다.") List<ChecklistItemResponse> items,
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
        @Schema(
                description = "이 문서에서 마지막으로 항목을 확정한 시각. 확정한 항목이 없으면 null",
                nullable = true,
                example = "2026-11-02T10:00:00+09:00")
        OffsetDateTime confirmedAt,
        @Schema(description = "생성 시각", example = "2026-11-02T10:05:00+09:00") OffsetDateTime createdAt) {

    /** 마감이 없으면 {@code deadline} 관련 값은 모두 null이다. */
    public static ChecklistResponse of(
            Checklist checklist, List<ChecklistItemResponse> items, AnalysisDeadline deadline, Instant confirmedAt) {
        return new ChecklistResponse(
                checklist.getId(),
                checklist.getJobId(),
                checklist.getTitle(),
                items,
                deadline == null ? null : deadline.apiValue(),
                deadline == null ? null : deadline.hasTime(),
                deadline == null ? null : deadline.confirmed(),
                ApiDateTime.from(confirmedAt),
                ApiDateTime.from(checklist.getCreatedAt()));
    }
}
