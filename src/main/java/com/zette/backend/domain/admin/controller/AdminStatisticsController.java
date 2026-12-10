package com.zette.backend.domain.admin.controller;

import com.zette.backend.domain.admin.controller.docs.AdminStatisticsControllerDocs;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse;
import com.zette.backend.domain.admin.service.AdminStatisticsService;
import com.zette.backend.global.security.LoginUser;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/statistics")
public class AdminStatisticsController implements AdminStatisticsControllerDocs {

    private final AdminStatisticsService adminStatisticsService;

    public AdminStatisticsController(AdminStatisticsService adminStatisticsService) {
        this.adminStatisticsService = adminStatisticsService;
    }

    @Override
    @GetMapping
    public AdminStatisticsResponse getStatistics(
            @LoginUser Long adminUserId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return adminStatisticsService.getStatistics(adminUserId, from, to);
    }
}
