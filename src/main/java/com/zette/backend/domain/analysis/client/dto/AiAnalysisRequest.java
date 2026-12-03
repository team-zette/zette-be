package com.zette.backend.domain.analysis.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.OffsetDateTime;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;

/** AI 요청의 {@code metadata} 파트. 파일명은 {@code file} 파트의 {@code filename}으로 보낸다. */
@JsonNaming(SnakeCaseStrategy.class)
public record AiAnalysisRequest(
        String analysisJobId,
        String attemptId,
        OffsetDateTime requestedAt,
        String resultSchemaVersion,
        String language,
        String timezone,
        OffsetDateTime deadlineAt,
        @JsonIgnore String fileName) {
}
