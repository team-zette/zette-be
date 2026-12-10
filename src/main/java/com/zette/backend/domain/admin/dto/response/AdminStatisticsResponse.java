package com.zette.backend.domain.admin.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import java.time.LocalDate;
import java.util.List;

public record AdminStatisticsResponse(
        LocalDate from,
        LocalDate to,
        String timezone,
        Usage usage,
        Analysis analysis,
        boolean hasData) {

    public record Usage(long activeUserCount) {
    }

    public record Analysis(
            long requestCount,
            long succeededCount,
            long failedCount,
            long timedOutCount,
            long processingCount,
            Double successRate,
            long successRateDenominator,
            DurationMs durationMs,
            List<FileTypeAnalysis> byFileType) {
    }

    public record DurationMs(Long p50, Long p95) {
    }

    public record FileTypeAnalysis(
            AnalysisFileType fileType,
            long requestCount,
            long succeededCount,
            long failedCount,
            long timedOutCount,
            long processingCount) {
    }
}
