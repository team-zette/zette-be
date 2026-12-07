package com.zette.backend.domain.analysis.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

/**
 * 항목 수정·제외 요청. 보낸 값만 바꾸므로, 값을 보내지 않은 것과 {@code null}을 보낸 것을 구분한다.
 * 값의 형식은 서비스에서 확인한다.
 */
@Schema(description = "보낸 값만 변경합니다.")
public class UpdateAnalysisItemRequest {

    private JsonNode editedValue;
    private boolean editedValueSent;
    private JsonNode excluded;
    private boolean excludedSent;

    @Schema(
            description = "수정값 { text, normalizedValue }. null이면 수정 취소",
            type = "object",
            nullable = true,
            example = """
                    {"text": "2026년 11월 12일까지", "normalizedValue": {"dateType": "exact_date",
                    "startIso": "2026-11-12", "endIso": "2026-11-12", "timezone": null, "precision": "date",
                    "conflictValues": [], "notes": null}}""")
    public JsonNode getEditedValue() {
        return editedValue;
    }

    @JsonSetter("editedValue")
    public void setEditedValue(JsonNode editedValue) {
        this.editedValue = editedValue;
        this.editedValueSent = true;
    }

    @Schema(description = "제외 여부", type = "boolean", example = "false")
    public JsonNode getExcluded() {
        return excluded;
    }

    @JsonSetter("excluded")
    public void setExcluded(JsonNode excluded) {
        this.excluded = excluded;
        this.excludedSent = true;
    }

    public boolean editedValueSent() {
        return editedValueSent;
    }

    public boolean excludedSent() {
        return excludedSent;
    }
}
