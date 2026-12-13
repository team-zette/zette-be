package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.AnalysisItemStatus;
import com.zette.backend.domain.analysis.entity.ConfirmationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 분석 항목 (API 명세 4.1). JSON 값은 저장된 값(camelCase 키)을 그대로 내려준다. */
public record AnalysisItemResponse(
        @Schema(description = "항목 ID", example = "11") Long itemId,
        @Schema(description = "추출 상태", example = "PRESENT") AnalysisItemStatus itemStatus,
        @Schema(description = "원문 값", nullable = true, example = "2026년 11월 10일까지") String sourceValue,
        @Schema(description = "AI가 생성한 항목 제목", nullable = true, example = "월세 지원 신청 기간") String title,
        @Schema(description = "필드별 구조화 값", type = "object", nullable = true) JsonNode normalizedValue,
        @Schema(description = "원문 근거", nullable = true) String evidenceQuote,
        @Schema(description = "원문 위치", type = "object") JsonNode sourceLocation,
        @Schema(description = "검토 필요 여부", example = "true") boolean reviewRequired,
        @Schema(description = "검토 사유 코드 (AI 값 그대로)", example = "[\"date_incomplete\"]") List<String> reviewReasons,
        @Schema(description = "검토 사유 설명", nullable = true) String reviewNote,
        @Schema(description = "사용자 수정값 { text, normalizedValue }", type = "object", nullable = true)
        JsonNode editedValue,
        @Schema(description = "제외 여부", example = "false") boolean excluded,
        @Schema(description = "확정 상태", example = "DRAFT") ConfirmationStatus confirmationStatus,
        @Schema(
                description = """
                        마지막으로 확정한 값 { text, normalizedValue }. 재확정이 필요한 항목을 이전 값으로 되돌릴 때 쓴다. \
                        확정한 적 없거나 "제외로 확정"한 항목이면 null""",
                type = "object",
                nullable = true)
        JsonNode confirmedValue,
        @Schema(description = "마지막 확정 시각", nullable = true, example = "2026-11-02T10:05:00+09:00")
        OffsetDateTime confirmedAt) {

    public static AnalysisItemResponse from(AnalysisItem item, JsonMapper jsonMapper) {
        return new AnalysisItemResponse(
                item.getId(),
                item.getItemStatus(),
                item.getSourceValue(),
                item.getTitle(),
                readJson(item.getNormalizedValue(), jsonMapper),
                item.getEvidenceQuote(),
                readJson(item.getSourceLocation(), jsonMapper),
                item.isReviewRequired(),
                readStrings(item.getReviewReasons(), jsonMapper),
                item.getReviewNote(),
                readJson(item.getEditedValue(), jsonMapper),
                item.isExcluded(),
                item.getConfirmationStatus(),
                readJson(item.getConfirmedValue(), jsonMapper),
                ApiDateTime.from(item.getConfirmedAt()));
    }

    private static JsonNode readJson(String json, JsonMapper jsonMapper) {
        if (json == null) {
            return null;
        }
        JsonNode node = jsonMapper.readTree(json);
        return node.isNull() ? null : node;
    }

    private static List<String> readStrings(String json, JsonMapper jsonMapper) {
        List<String> values = new ArrayList<>();
        JsonNode node = readJson(json, jsonMapper);
        if (node != null) {
            node.forEach(value -> values.add(value.asString()));
        }
        return values;
    }
}
