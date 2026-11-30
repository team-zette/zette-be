package com.zette.backend.domain.schedule.dto.response;

public record ScheduleResponse(
        Long scheduleId,
        Long jobId,
        Long sourceItemId,
        String type,
        String name,
        String startDate,
        String endDate,
        String deadline) {
}
