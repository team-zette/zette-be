package com.zette.backend.domain.analysis.client.dto;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * AI 응답(계약 0.1.2, 결과 1.0.0). 성공과 실패 모두 HTTP 200이라 {@code status}로 구분한다.
 * 모르는 필드는 무시한다.
 *
 * @param documentTitle 공고 제목. 성공 응답에만 있고, 찾지 못하면 null
 */
@JsonNaming(SnakeCaseStrategy.class)
public record AiAnalysisResponse(
        String resultSchemaVersion,
        String status,
        String documentTitle,
        RequestContext requestContext,
        AnalysisResult analysisResult,
        AiError error,
        ExecutionMetadata executionMetadata) {

    public boolean isSuccess() {
        return "success".equals(status);
    }

    public boolean isFailure() {
        return "failure".equals(status);
    }

    @JsonNaming(SnakeCaseStrategy.class)
    public record RequestContext(String analysisJobId, String attemptId) {
    }

    /** {@code fields}의 키는 {@code periods} 같은 AI 필드 이름이다. */
    public record AnalysisResult(Map<String, List<Item>> fields) {
    }

    @JsonNaming(SnakeCaseStrategy.class)
    public record Item(
            String itemId,
            String itemStatus,
            String sourceValue,
            String title,
            JsonNode normalizedValue,
            String evidenceQuote,
            JsonNode sourceLocation,
            Boolean reviewRequired,
            List<String> reviewReasons,
            String reviewNote) {
    }

    /** 진단용 {@code message}는 원문이 섞일 수 있어 읽지 않는다. */
    @JsonNaming(SnakeCaseStrategy.class)
    public record AiError(
            String category, String code, Boolean retryable, Boolean requiresReupload, String failedStage) {
    }

    @JsonNaming(SnakeCaseStrategy.class)
    public record ExecutionMetadata(
            String analysisVersion,
            String geminiModelId,
            String preprocessingVersion,
            Integer inputTokens,
            JsonNode stageDurations,
            Long totalDurationMs,
            DocumentStatistics documentStatistics) {
    }

    /** 문서 통계 (성공 응답). 값은 0 이상 정수이며, 파일 형식상 셀 수 없으면 null이다. */
    @JsonNaming(SnakeCaseStrategy.class)
    public record DocumentStatistics(
            Integer pageCount, Integer tableCount, Integer paragraphCount, Integer ocrPageCount) {
    }
}
