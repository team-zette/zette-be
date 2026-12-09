package com.zette.backend.domain.analysis.dto.request;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;

public record ConfirmAnalysisItemsRequest(
        @ArraySchema(
                arraySchema = @Schema(description = "확정할 분석 항목 ID. 같은 ID는 한 번만 처리합니다."),
                schema = @Schema(example = "11"))
        @NotEmpty List<@NotNull @Positive Long> itemIds) {
}
