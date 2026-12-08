package com.zette.backend.domain.checklist.dto.response;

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
            @Schema(description = "체크리스트 제목", example = "notice.pdf") String title,
            @Schema(description = "항목 수 (삭제한 항목 제외)", example = "5") long totalCount,
            @Schema(description = "완료한 항목 수 (삭제한 항목 제외)", example = "2") long completedCount,
            @Schema(description = "생성 시각", example = "2026-11-02T10:05:00+09:00") OffsetDateTime createdAt) {

        public static Item of(Checklist checklist, long totalCount, long completedCount) {
            return new Item(
                    checklist.getId(),
                    checklist.getJobId(),
                    checklist.getTitle(),
                    totalCount,
                    completedCount,
                    ApiDateTime.from(checklist.getCreatedAt()));
        }
    }
}
