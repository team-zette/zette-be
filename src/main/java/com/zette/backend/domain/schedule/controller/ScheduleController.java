package com.zette.backend.domain.schedule.controller;

import com.zette.backend.domain.schedule.dto.request.CreateSchedulesRequest;
import com.zette.backend.domain.schedule.dto.response.CreateSchedulesResponse;
import com.zette.backend.domain.schedule.service.ScheduleService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("local")
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @PostMapping
    public ResponseEntity<CreateSchedulesResponse> createSchedules(
            @Valid @RequestBody CreateSchedulesRequest request) {
        CreateSchedulesResponse response = scheduleService.createSchedules(1L, request.jobId());
        return ResponseEntity.status(response.created() ? 201 : 200)
                .location(URI.create("/api/schedules?jobId=" + request.jobId()))
                .body(response);
    }
}
