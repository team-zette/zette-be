package com.zette.backend.domain.integration.calendar.dto;

import java.time.Instant;

public record CalendarExportResponse(
        long scheduleId,
        String provider,
        String status,
        String externalEventId,
        Instant syncedAt) {
}
