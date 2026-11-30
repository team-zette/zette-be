package com.zette.backend.domain.schedule.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

public record CreateSchedulesResponse(
        List<ScheduleResponse> items,
        List<SkippedScheduleItemResponse> skippedItems,
        @JsonIgnore boolean created) {
}
