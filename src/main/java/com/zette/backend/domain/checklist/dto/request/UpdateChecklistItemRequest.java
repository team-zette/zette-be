package com.zette.backend.domain.checklist.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

/**
 * 항목명·완료 상태 변경 요청. 보낸 값만 바꾸므로, 값을 보내지 않은 것과 {@code null}을 보낸 것을 구분한다.
 * 값의 형식은 서비스에서 확인한다.
 */
@Schema(description = "보낸 값만 변경합니다. name, completed 중 하나 이상을 보내야 합니다.")
public class UpdateChecklistItemRequest {

    private JsonNode name;
    private boolean nameSent;
    private JsonNode completed;
    private boolean completedSent;

    @Schema(description = "항목 이름 (앞뒤 공백 제외 1~255자)", type = "string", example = "주민등록등본 1부")
    public JsonNode getName() {
        return name;
    }

    @JsonSetter("name")
    public void setName(JsonNode name) {
        this.name = name;
        this.nameSent = true;
    }

    @Schema(description = "완료 여부", type = "boolean", example = "true")
    public JsonNode getCompleted() {
        return completed;
    }

    @JsonSetter("completed")
    public void setCompleted(JsonNode completed) {
        this.completed = completed;
        this.completedSent = true;
    }

    public boolean nameSent() {
        return nameSent;
    }

    public boolean completedSent() {
        return completedSent;
    }
}
