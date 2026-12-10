package com.zette.backend.domain.analysis.dto.request;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;

public record ResolvePendingChangesRequest(
        @ArraySchema(
                arraySchema = @Schema(description = "반영할 변경 ID. 없으면 빈 배열", requiredMode = Schema.RequiredMode.REQUIRED),
                schema = @Schema(example = "41"))
        @NotNull List<@NotNull @Positive Long> applyChangeIds,
        @ArraySchema(
                arraySchema = @Schema(description = "무시할 변경 ID. 없으면 빈 배열", requiredMode = Schema.RequiredMode.REQUIRED),
                schema = @Schema(example = "42"))
        @NotNull List<@NotNull @Positive Long> discardChangeIds) {
}
