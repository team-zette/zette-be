package com.zette.backend.domain.schedule.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateSchedulesRequest(
        @NotNull @Positive Long jobId) {
}
