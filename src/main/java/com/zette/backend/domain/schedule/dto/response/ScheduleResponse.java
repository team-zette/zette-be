package com.zette.backend.domain.schedule.dto.response;

public record ScheduleResponse(
        Long scheduleId,
        Long jobId,
        Long sourceItemId,
        String type,
        String name,
        String startDate,
        String endDate,
        String deadline,
        GoogleCalendarSyncResponse googleCalendar) {

    public ScheduleResponse(
            Long scheduleId,
            Long jobId,
            Long sourceItemId,
            String type,
            String name,
            String startDate,
            String endDate,
            String deadline) {
        this(scheduleId, jobId, sourceItemId, type, name, startDate, endDate, deadline,
                GoogleCalendarSyncResponse.notRegistered());
    }
}
