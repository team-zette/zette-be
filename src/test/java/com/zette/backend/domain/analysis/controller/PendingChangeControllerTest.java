package com.zette.backend.domain.analysis.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.analysis.dto.request.ResolvePendingChangesRequest;
import com.zette.backend.domain.analysis.dto.response.PendingChangeListResponse;
import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import com.zette.backend.domain.analysis.entity.PendingChangeType;
import com.zette.backend.domain.analysis.service.PendingChangeService;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@ActiveProfiles("local")
@WebMvcTest(PendingChangeController.class)
@Import(MockMvcTestSecurityConfig.class)
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class PendingChangeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PendingChangeService pendingChangeService;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void pendingChangesHaveBeforeAndAfterValues() throws Exception {
        when(pendingChangeService.getPendingChanges(1L, 123L)).thenReturn(new PendingChangeListResponse(List.of(
                new PendingChangeListResponse.Item(41L, 12L, PendingChangeTargetType.SCHEDULE, 31L,
                        PendingChangeType.UPDATE,
                        jsonMapper.readTree("{\"name\": \"마감\", \"deadline\": \"2026-11-10\"}"),
                        jsonMapper.readTree("{\"name\": \"마감\", \"deadline\": \"2026-11-12\"}")),
                new PendingChangeListResponse.Item(42L, 15L, PendingChangeTargetType.CHECKLIST_ITEM, 7L,
                        PendingChangeType.DELETE, jsonMapper.readTree("{\"name\": \"등본\"}"), null))));

        mockMvc.perform(get("/api/analysis-jobs/123/pending-changes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].changeId").value(41))
                .andExpect(jsonPath("$.items[0].sourceItemId").value(12))
                .andExpect(jsonPath("$.items[0].targetType").value("SCHEDULE"))
                .andExpect(jsonPath("$.items[0].targetId").value(31))
                .andExpect(jsonPath("$.items[0].changeType").value("UPDATE"))
                .andExpect(jsonPath("$.items[0].before.deadline").value("2026-11-10"))
                .andExpect(jsonPath("$.items[0].after.deadline").value("2026-11-12"))
                .andExpect(jsonPath("$.items[1].changeType").value("DELETE"))
                .andExpect(jsonPath("$.items[1].after").isEmpty());
    }

    @Test
    void otherUsersJobIsNotFound() throws Exception {
        when(pendingChangeService.getPendingChanges(eq(1L), any(Long.class)))
                .thenThrow(new BusinessException(CommonErrorCode.NOT_FOUND));

        mockMvc.perform(get("/api/analysis-jobs/999/pending-changes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void resolvePassesBothLists() throws Exception {
        when(pendingChangeService.resolve(eq(1L), eq(123L), any()))
                .thenReturn(new PendingChangeListResponse(List.of()));

        mockMvc.perform(post("/api/analysis-jobs/123/pending-changes/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"applyChangeIds\": [41], \"discardChangeIds\": [42]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        ArgumentCaptor<ResolvePendingChangesRequest> request =
                ArgumentCaptor.forClass(ResolvePendingChangesRequest.class);
        verify(pendingChangeService).resolve(eq(1L), eq(123L), request.capture());
        assertThat(request.getValue().applyChangeIds()).containsExactly(41L);
        assertThat(request.getValue().discardChangeIds()).containsExactly(42L);
    }

    @Test
    void missingListIsRejected() throws Exception {
        mockMvc.perform(post("/api/analysis-jobs/123/pending-changes/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"applyChangeIds\": [41]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mockMvc.perform(post("/api/analysis-jobs/123/pending-changes/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"applyChangeIds\": [0], \"discardChangeIds\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(pendingChangeService);
    }
}
