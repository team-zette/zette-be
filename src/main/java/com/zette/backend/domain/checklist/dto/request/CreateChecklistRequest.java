package com.zette.backend.domain.checklist.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateChecklistRequest(
        @Schema(description = "분석 작업 ID", example = "123") @NotNull @Positive Long jobId) {
}
