package com.zette.backend.domain.checklist.repository;

/** 체크리스트 1개의 항목 수. 삭제한 항목은 세지 않는다. */
public record ChecklistItemCounts(Long checklistId, long totalCount, long completedCount) {
}
