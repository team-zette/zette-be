package com.zette.backend.domain.checklist.dto.response;

import com.zette.backend.domain.checklist.entity.Checklist;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public record ChecklistResponse(
        @Schema(description = "체크리스트 ID", example = "5") Long checklistId,
        @Schema(description = "분석 작업 ID", example = "123") Long jobId,
        @Schema(description = "체크리스트 제목. 지금은 분석한 파일명", example = "notice.pdf") String title,
        @Schema(description = "항목. 서류 → 할 일 순서이며 삭제한 항목은 빠진다.") List<ChecklistItemResponse> items,
        @Schema(description = "생성 시각", example = "2026-11-02T10:05:00+09:00") OffsetDateTime createdAt) {

    public static ChecklistResponse of(Checklist checklist, List<ChecklistItemResponse> items) {
        return new ChecklistResponse(
                checklist.getId(),
                checklist.getJobId(),
                checklist.getTitle(),
                items,
                ApiDateTime.from(checklist.getCreatedAt()));
    }
}
