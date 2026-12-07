package com.zette.backend.domain.analysis.repository;

/**
 * 분석 작업 1건의 항목 수. 제외한 항목은 {@code excludedCount}에만 센다.
 *
 * @param itemCount 제외하지 않은 항목 수 ({@code confirmedCount + unconfirmedCount})
 * @param unconfirmedCount 확정 전({@code DRAFT}, {@code NEEDS_RECONFIRM}) 항목 수
 * @param todoCount 제외하지 않은 "해야 할 일" 항목 수
 */
public record AnalysisItemCounts(
        Long jobId, long itemCount, long confirmedCount, long unconfirmedCount, long excludedCount, long todoCount) {

    public static AnalysisItemCounts empty(Long jobId) {
        return new AnalysisItemCounts(jobId, 0, 0, 0, 0, 0);
    }
}
