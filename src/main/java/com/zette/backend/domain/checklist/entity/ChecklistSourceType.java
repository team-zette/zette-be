package com.zette.backend.domain.checklist.entity;

/** 체크리스트 항목을 만든 분석 항목의 종류. 분석 항목의 {@code field_type} 값과 같다. */
public enum ChecklistSourceType {
    /** 제출 서류 */
    REQUIRED_DOCUMENT,
    /** 해야 할 일 */
    REQUIRED_ACTION
}
