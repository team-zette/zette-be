package com.zette.backend.domain.admin.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.Analysis;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.DurationMs;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.Usage;
import com.zette.backend.domain.admin.service.AdminStatisticsService;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.domain.admin.exception.AdminErrorCode;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@ActiveProfiles("local")
@WebMvcTest(AdminStatisticsController.class)
@Import(MockMvcTestSecurityConfig.class)
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class AdminStatisticsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminStatisticsService adminStatisticsService;

    @Test
    void returnsStatistics() throws Exception {
        when(adminStatisticsService.getStatistics(1L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3)))
                .thenReturn(new AdminStatisticsResponse(
                        LocalDate.of(2026, 11, 1),
                        LocalDate.of(2026, 11, 3),
                        "Asia/Seoul",
                        new Usage(4),
                        new Analysis(10, 7, 2, 1, 0, 0.7, 10,
                                new DurationMs(20_000L, 90_000L),
                                List.of(new AdminStatisticsResponse.FileTypeAnalysis(
                                        AnalysisFileType.PDF, 10, 7, 2, 1, 0,
                                        new DurationMs(20_000L, 90_000L))),
                                List.of(new AdminStatisticsResponse.DailyAnalysis(
                                        LocalDate.of(2026, 11, 1), 3)),
                                List.of()),
                        true));

        mockMvc.perform(get("/api/admin/statistics")
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
                .andExpect(jsonPath("$.usage.activeUserCount").value(4))
                .andExpect(jsonPath("$.analysis.successRate").value(0.7))
                .andExpect(jsonPath("$.hasData").value(true));
    }

    @Test
    void malformedDateReturns400() throws Exception {
        mockMvc.perform(get("/api/admin/statistics")
                        .param("from", "2026-11-01")
                        .param("to", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void statisticsUnavailableReturns503() throws Exception {
        when(adminStatisticsService.getStatistics(1L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 1)))
                .thenThrow(new BusinessException(AdminErrorCode.STATISTICS_UNAVAILABLE));

        mockMvc.perform(get("/api/admin/statistics")
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-01"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("STATISTICS_UNAVAILABLE"));
    }
}
