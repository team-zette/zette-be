package com.zette.backend.domain.schedule.dto.request;

import com.zette.backend.domain.schedule.exception.ScheduleApiException;
import java.util.Set;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

public record UpdateScheduleRequest(
        JsonNode name,
        JsonNode deadline) {

    private static final Set<String> ALLOWED_FIELDS = Set.of("name", "deadline");

    public static UpdateScheduleRequest from(JsonNode requestBody) {
        if (requestBody == null || !requestBody.isObject()) {
            throw invalidRequest();
        }
        if (requestBody.propertyNames().stream().anyMatch(field -> !ALLOWED_FIELDS.contains(field))) {
            throw invalidRequest();
        }
        return new UpdateScheduleRequest(requestBody.get("name"), requestBody.get("deadline"));
    }

    private static ScheduleApiException invalidRequest() {
        return new ScheduleApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값을 확인해 주세요.");
    }
}
