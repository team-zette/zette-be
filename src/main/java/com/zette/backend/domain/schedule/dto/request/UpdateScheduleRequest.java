package com.zette.backend.domain.schedule.dto.request;

import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.util.Set;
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

    private static BusinessException invalidRequest() {
        return new BusinessException(CommonErrorCode.INVALID_REQUEST);
    }
}
