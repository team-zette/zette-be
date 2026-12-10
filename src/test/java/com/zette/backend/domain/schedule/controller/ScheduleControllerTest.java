package com.zette.backend.domain.schedule.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.schedule.dto.request.UpdateScheduleRequest;
import com.zette.backend.domain.schedule.dto.response.CreateSchedulesResponse;
import com.zette.backend.domain.schedule.dto.response.GoogleCalendarSyncResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleResponse;
import com.zette.backend.domain.schedule.exception.ScheduleErrorCode;
import com.zette.backend.domain.schedule.service.ScheduleService;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.util.List;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@ActiveProfiles("local")
@WebMvcTest(ScheduleController.class)
@Import(MockMvcTestSecurityConfig.class)
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class ScheduleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ScheduleService scheduleService;

    @Test
    void createSchedulesReturns201WithoutLocationHeader() throws Exception {
        when(scheduleService.createSchedules(1L, 1001L))
                .thenReturn(new CreateSchedulesResponse(List.of(), List.of(), true));

        mockMvc.perform(post("/api/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":1001}"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.skippedItems").isArray());

        verify(scheduleService).createSchedules(1L, 1001L);
    }

    @Test
    void getSchedulesForwardsDateRangeAndReturnsItems() throws Exception {
        ScheduleResponse schedule = deadlineSchedule(31L);
        when(scheduleService.getSchedules(1L, "2026-12-01", "2026-12-31"))
                .thenReturn(List.of(schedule));

        mockMvc.perform(get("/api/schedules")
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].scheduleId").value(31))
                .andExpect(jsonPath("$.items[0].type").value("DEADLINE"))
                .andExpect(jsonPath("$.items[0].googleCalendar.registered").value(true))
                .andExpect(jsonPath("$.items[0].googleCalendar.status").value("SUCCEEDED"));

        verify(scheduleService).getSchedules(1L, "2026-12-01", "2026-12-31");
    }

    @Test
    void patchSchedulesRejectsUnknownFieldBeforeCallingService() throws Exception {
        mockMvc.perform(patch("/api/schedules/{scheduleId}", 31L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unexpected\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(scheduleService);
    }

    @Test
    void patchSchedulesReturnsUpdatedSchedule() throws Exception {
        ScheduleResponse updated = new ScheduleResponse(
                31L, 123L, 11L, "DEADLINE", "수정된 서류 제출 마감", null, null, "2026-12-12");
        when(scheduleService.updateSchedule(eq(1L), eq(31L), org.mockito.ArgumentMatchers.any(UpdateScheduleRequest.class)))
                .thenReturn(updated);

        mockMvc.perform(patch("/api/schedules/{scheduleId}", 31L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"수정된 서류 제출 마감\",\"deadline\":\"2026-12-12\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("수정된 서류 제출 마감"))
                .andExpect(jsonPath("$.deadline").value("2026-12-12"));

        verify(scheduleService).updateSchedule(eq(1L), eq(31L), org.mockito.ArgumentMatchers.any(UpdateScheduleRequest.class));
    }

    @Test
    void deleteSchedulesReturns204() throws Exception {
        doNothing().when(scheduleService).deleteSchedule(1L, 31L);

        mockMvc.perform(delete("/api/schedules/{scheduleId}", 31L))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(scheduleService).deleteSchedule(1L, 31L);
    }

    @Test
    void scheduleServiceNotFoundIsReturnedAs404() throws Exception {
        when(scheduleService.getSchedules(1L, null, null))
                .thenThrow(new BusinessException(CommonErrorCode.NOT_FOUND, "일정을 찾을 수 없습니다."));

        mockMvc.perform(get("/api/schedules"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void noConfirmedItemsIsReturnedAs409() throws Exception {
        when(scheduleService.createSchedules(1L, 1001L))
                .thenThrow(new BusinessException(ScheduleErrorCode.NO_CONFIRMED_ITEMS));

        mockMvc.perform(post("/api/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":1001}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_CONFIRMED_ITEMS"))
                .andExpect(jsonPath("$.message").value("일정으로 만들 확정 항목이 없습니다."));
    }

    private ScheduleResponse deadlineSchedule(long scheduleId) {
        return new ScheduleResponse(
                scheduleId, 123L, 11L, "DEADLINE", "서류 제출 마감", null, null, "2026-12-10",
                new GoogleCalendarSyncResponse(true, "SUCCEEDED", Instant.parse("2026-12-10T01:00:00Z")));
    }
}
