package com.zette.backend.domain.schedule.controller;

import com.zette.backend.domain.schedule.controller.docs.ScheduleControllerDocs;
import com.zette.backend.domain.schedule.dto.request.CreateSchedulesRequest;
import com.zette.backend.domain.schedule.dto.request.UpdateScheduleRequest;
import com.zette.backend.domain.schedule.dto.response.CreateSchedulesResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleListResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleResponse;
import com.zette.backend.domain.schedule.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@Profile("local")
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController implements ScheduleControllerDocs {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @PostMapping
    @Override
    public ResponseEntity<CreateSchedulesResponse> createSchedules(
            @Valid @RequestBody CreateSchedulesRequest request) {
        CreateSchedulesResponse response = scheduleService.createSchedules(1L, request.jobId());
        return ResponseEntity.status(response.created() ? 201 : 200)
                .body(response);
    }

    @GetMapping
    @Override
    public ScheduleListResponse getSchedules(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return new ScheduleListResponse(scheduleService.getSchedules(1L, from, to));
    }

    @PatchMapping("/{scheduleId}")
    @Override
    public ScheduleResponse updateSchedule(
            @PathVariable long scheduleId,
            @RequestBody(required = false) JsonNode requestBody) {
        return scheduleService.updateSchedule(1L, scheduleId, UpdateScheduleRequest.from(requestBody));
    }

    @DeleteMapping("/{scheduleId}")
    @Override
    public ResponseEntity<Void> deleteSchedule(@PathVariable long scheduleId) {
        scheduleService.deleteSchedule(1L, scheduleId);
        return ResponseEntity.noContent().build();
    }
}
