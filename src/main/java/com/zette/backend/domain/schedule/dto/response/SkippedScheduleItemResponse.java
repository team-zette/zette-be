package com.zette.backend.domain.schedule.dto.response;

public record SkippedScheduleItemResponse(
        Long sourceItemId,
        String reason) {
}
