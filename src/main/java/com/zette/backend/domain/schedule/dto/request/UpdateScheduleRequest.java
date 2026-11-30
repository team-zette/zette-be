package com.zette.backend.domain.schedule.dto.request;

import tools.jackson.databind.JsonNode;

public record UpdateScheduleRequest(
        JsonNode name,
        JsonNode deadline) {
}
