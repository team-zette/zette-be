package com.zette.backend.domain.checklist.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.checklist.dto.request.UpdateChecklistItemRequest;
import com.zette.backend.domain.checklist.dto.response.ChecklistItemResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistListResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistResponse;
import com.zette.backend.domain.checklist.entity.ChecklistSourceType;
import com.zette.backend.domain.checklist.exception.ChecklistErrorCode;
import com.zette.backend.domain.checklist.service.ChecklistService;
import com.zette.backend.domain.checklist.service.ChecklistService.ChecklistCreation;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
@WebMvcTest(ChecklistController.class)
@Import(MockMvcTestSecurityConfig.class)
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class ChecklistControllerTest {

    private static final String URL = "/api/checklists";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChecklistService checklistService;

    @Test
    void newChecklistReturns201() throws Exception {
        when(checklistService.create(1L, 123L)).thenReturn(new ChecklistCreation(checklist(), true));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"jobId\": 123}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.checklistId").value(5))
                .andExpect(jsonPath("$.jobId").value(123))
                .andExpect(jsonPath("$.title").value("청년 월세 공고"))
                .andExpect(jsonPath("$.fileName").value("notice.pdf"))
                .andExpect(jsonPath("$.items[0].itemId").value(21))
                .andExpect(jsonPath("$.items[0].sourceItemId").value(12))
                .andExpect(jsonPath("$.items[0].sourceType").value("REQUIRED_DOCUMENT"))
                .andExpect(jsonPath("$.items[0].name").value("주민등록등본"))
                .andExpect(jsonPath("$.items[0].completed").value(false))
                .andExpect(jsonPath("$.createdAt").value("2026-11-02T10:05:00+09:00"));
    }

    @Test
    void existingChecklistReturns200() throws Exception {
        when(checklistService.create(1L, 123L)).thenReturn(new ChecklistCreation(checklist(), false));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"jobId\": 123}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklistId").value(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"jobId\": null}", "{\"jobId\": 0}", "{\"jobId\": \"abc\"}", "not json"})
    void invalidCreateRequestReturns400(String body) throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(checklistService);
    }

    @Test
    void noConfirmedItemsReturns409() throws Exception {
        when(checklistService.create(1L, 123L))
                .thenThrow(new BusinessException(ChecklistErrorCode.NO_CONFIRMED_ITEMS));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"jobId\": 123}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_CONFIRMED_ITEMS"))
                .andExpect(jsonPath("$.message").value("체크리스트로 만들 확정 항목이 없습니다."));
    }

    @Test
    void listUsesDefaultPage() throws Exception {
        when(checklistService.getChecklists(1L, 0, 20)).thenReturn(new ChecklistListResponse(
                List.of(new ChecklistListResponse.Item(
                        5L, 123L, null, "notice.pdf", 5, 2, "2026-11-10", false, false,
                        OffsetDateTime.parse("2026-11-02T10:05:00+09:00"))),
                0, 20, 1));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].totalCount").value(5))
                .andExpect(jsonPath("$.items[0].completedCount").value(2))
                .andExpect(jsonPath("$.items[0].title").value(nullValue()))
                .andExpect(jsonPath("$.items[0].fileName").value("notice.pdf"))
                .andExpect(jsonPath("$.items[0].deadline").value("2026-11-10"))
                .andExpect(jsonPath("$.items[0].deadlineHasTime").value(false))
                .andExpect(jsonPath("$.items[0].deadlineConfirmed").value(false))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(checklistService).getChecklists(1L, 0, 20);
    }

    @Test
    void detailReturnsChecklist() throws Exception {
        when(checklistService.getChecklist(1L, 5L)).thenReturn(checklist());

        mockMvc.perform(get(URL + "/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("주민등록등본"))
                .andExpect(jsonPath("$.deadline").value("2026-11-10T18:00:00+09:00"))
                .andExpect(jsonPath("$.deadlineHasTime").value(true))
                .andExpect(jsonPath("$.deadlineConfirmed").value(true))
                .andExpect(jsonPath("$.confirmedAt").value("2026-11-02T10:00:00+09:00"));
    }

    @Test
    void missingChecklistReturns404() throws Exception {
        when(checklistService.getChecklist(1L, 5L)).thenThrow(new BusinessException(CommonErrorCode.NOT_FOUND));

        mockMvc.perform(get(URL + "/5"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void invalidChecklistIdReturns400() throws Exception {
        mockMvc.perform(get(URL + "/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void updateItemReturnsChangedItem() throws Exception {
        when(checklistService.updateItem(eq(1L), eq(21L), any())).thenReturn(
                new ChecklistItemResponse(21L, 12L, ChecklistSourceType.REQUIRED_DOCUMENT, "주민등록등본 1부", true));

        mockMvc.perform(patch("/api/checklist-items/21").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"주민등록등본 1부\", \"completed\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemId").value(21))
                .andExpect(jsonPath("$.name").value("주민등록등본 1부"))
                .andExpect(jsonPath("$.completed").value(true));

        ArgumentCaptor<UpdateChecklistItemRequest> captor = ArgumentCaptor.forClass(UpdateChecklistItemRequest.class);
        verify(checklistService).updateItem(eq(1L), eq(21L), captor.capture());
        assertThat(captor.getValue().nameSent()).isTrue();
        assertThat(captor.getValue().completedSent()).isTrue();
    }

    @Test
    void updateOnlyCompletedMarksNameAsNotSent() throws Exception {
        when(checklistService.updateItem(eq(1L), eq(21L), any())).thenReturn(
                new ChecklistItemResponse(21L, 12L, ChecklistSourceType.REQUIRED_DOCUMENT, "주민등록등본", true));

        mockMvc.perform(patch("/api/checklist-items/21").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\": true}"))
                .andExpect(status().isOk());

        ArgumentCaptor<UpdateChecklistItemRequest> captor = ArgumentCaptor.forClass(UpdateChecklistItemRequest.class);
        verify(checklistService).updateItem(eq(1L), eq(21L), captor.capture());
        assertThat(captor.getValue().nameSent()).isFalse();
        assertThat(captor.getValue().completedSent()).isTrue();
    }

    @Test
    void invalidUpdateBodyReturns400() throws Exception {
        mockMvc.perform(patch("/api/checklist-items/21").contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(checklistService);
    }

    @Test
    void deleteItemReturns204() throws Exception {
        mockMvc.perform(delete("/api/checklist-items/21"))
                .andExpect(status().isNoContent());

        verify(checklistService).deleteItem(1L, 21L);
    }

    @Test
    void deletingMissingItemReturns404() throws Exception {
        doThrow(new BusinessException(CommonErrorCode.NOT_FOUND)).when(checklistService).deleteItem(1L, 21L);

        mockMvc.perform(delete("/api/checklist-items/21"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void invalidItemIdReturns400() throws Exception {
        mockMvc.perform(delete("/api/checklist-items/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private ChecklistResponse checklist() {
        return new ChecklistResponse(
                5L, 123L, "청년 월세 공고", "notice.pdf",
                List.of(new ChecklistItemResponse(21L, 12L, ChecklistSourceType.REQUIRED_DOCUMENT, "주민등록등본", false)),
                "2026-11-10T18:00:00+09:00", true, true,
                OffsetDateTime.parse("2026-11-02T10:00:00+09:00"),
                OffsetDateTime.parse("2026-11-02T10:05:00+09:00"));
    }
}
