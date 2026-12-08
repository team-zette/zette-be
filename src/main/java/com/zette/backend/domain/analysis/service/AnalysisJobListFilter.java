package com.zette.backend.domain.analysis.service;

/** 문서 목록의 상태 구분. 화면의 필터 칩과 같다. */
public enum AnalysisJobListFilter {
    /** 전체 */
    ALL,
    /** 분석 중 ({@code PROCESSING}) */
    PROCESSING,
    /** 분석 실패 ({@code FAILED}, {@code TIMED_OUT}) */
    FAILED,
    /** 분석 완료, 확정 전 항목이 있음 */
    UNCONFIRMED,
    /** 분석 완료, 확정 전 항목이 없음 */
    CONFIRMED
}
