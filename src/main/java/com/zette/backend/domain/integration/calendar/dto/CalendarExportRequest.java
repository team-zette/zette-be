package com.zette.backend.domain.integration.calendar.dto;

import com.zette.backend.domain.integration.calendar.CalendarExportAction;
import jakarta.validation.constraints.NotNull;

public record CalendarExportRequest(@NotNull CalendarExportAction action) {
}
