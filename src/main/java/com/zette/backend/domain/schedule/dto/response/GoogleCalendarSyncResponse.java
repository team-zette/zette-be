package com.zette.backend.domain.schedule.dto.response;

import java.time.Instant;

public record GoogleCalendarSyncResponse(
        boolean registered,
        String status,
        Instant syncedAt) {

    public static GoogleCalendarSyncResponse notRegistered() {
        return new GoogleCalendarSyncResponse(false, null, null);
    }
}
