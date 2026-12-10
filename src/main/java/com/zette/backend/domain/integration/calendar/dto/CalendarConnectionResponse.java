package com.zette.backend.domain.integration.calendar.dto;

import com.zette.backend.domain.integration.calendar.CalendarConnectionStatus;
import java.time.Instant;

public record CalendarConnectionResponse(
        String provider,
        CalendarConnectionStatus status,
        Instant connectedAt,
        boolean reauthRequired) {
}
