package com.zette.backend.domain.checklist.dto.response;

import com.zette.backend.domain.checklist.entity.ChecklistSourceType;
import com.zette.backend.domain.checklist.repository.ChecklistItemView;
import io.swagger.v3.oas.annotations.media.Schema;

public record ChecklistItemResponse(
        @Schema(description = "체크리스트 항목 ID", example = "21") Long itemId,
        @Schema(description = "원본 분석 항목 ID", example = "12") Long sourceItemId,
        @Schema(description = "원본 분석 항목 종류", example = "REQUIRED_DOCUMENT") ChecklistSourceType sourceType,
        @Schema(description = "항목 이름", example = "주민등록등본") String name,
        @Schema(description = "완료 여부", example = "false") boolean completed) {

    public static ChecklistItemResponse from(ChecklistItemView view) {
        return new ChecklistItemResponse(
                view.itemId(),
                view.sourceItemId(),
                ChecklistSourceType.valueOf(view.sourceFieldType().name()),
                view.name(),
                view.completed());
    }
}
