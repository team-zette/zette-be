package com.zette.backend.domain.integration.calendar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GoogleCalendarIntegrationServiceTest {

    @Test
    void formatsTimedEventDateTimeWithSeconds() {
        assertEquals(
                "2026-12-31T18:00:00+09:00",
                GoogleCalendarIntegrationService.formatGoogleDateTime(Instant.parse("2026-12-31T09:00:00Z")));
    }

    @Test
    void extractsOAuthErrorStringAsReason() {
        assertEquals(
                "invalid_grant",
                GoogleCalendarIntegrationService.extractGoogleApiReason(
                        JsonMapper.builder().build(),
                        "{\"error\":\"invalid_grant\",\"error_description\":\"Bad Request\"}"));
    }
}
