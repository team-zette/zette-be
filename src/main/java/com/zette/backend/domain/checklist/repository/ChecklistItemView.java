package com.zette.backend.domain.checklist.repository;

import com.zette.backend.domain.analysis.entity.AnalysisFieldType;

/** 체크리스트 항목과 원본 분석 항목의 종류. */
public record ChecklistItemView(
        Long itemId, Long sourceItemId, AnalysisFieldType sourceFieldType, String name, boolean completed) {
}
