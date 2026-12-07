package com.zette.backend.domain.checklist.dto.response;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** 저장된 시각을 API 형식({@code 2026-11-02T10:00:00+09:00})으로 바꾼다. */
final class ApiDateTime {

    private static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");

    private ApiDateTime() {
    }

    static OffsetDateTime from(Instant instant) {
        return instant == null
                ? null
                : instant.truncatedTo(ChronoUnit.SECONDS).atZone(SERVICE_TIME_ZONE).toOffsetDateTime();
    }
}
