package com.zette.backend.domain.analysis.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import com.zette.backend.domain.analysis.dto.response.AnalysisItemResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisResultResponse;
import com.zette.backend.domain.analysis.dto.response.ConfirmAnalysisItemsResponse;
import com.zette.backend.domain.analysis.entity.AnalysisFieldType;
import com.zette.backend.domain.analysis.entity.AnalysisItemStatus;
import com.zette.backend.domain.analysis.entity.ConfirmationStatus;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.service.AnalysisConfirmService;
import com.zette.backend.domain.analysis.service.AnalysisResultService;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import com.zette.backend.global.exception.BusinessException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@ActiveProfiles("local")
@WebMvcTest(AnalysisResultController.class)
@Import(MockMvcTestSecurityConfig.class)
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class AnalysisResultControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnalysisResultService analysisResultService;

    @MockitoBean
    private AnalysisConfirmService analysisConfirmService;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void resultContainsAllSixFields() throws Exception {
        when(analysisResultService.getResult(1L, 123L)).thenReturn(new AnalysisResultResponse(
                123L, "notice.pdf", "청년 월세 공고", OffsetDateTime.parse("2026-11-02T10:01:00+09:00"),
                new AnalysisResultResponse.DocumentStatistics(5, null, 70, 0),
                AnalysisResultResponse.Fields.of(Map.of(AnalysisFieldType.PERIOD, List.of(item())))));

        mockMvc.perform(get("/api/analysis-jobs/123/result"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(123))
                .andExpect(jsonPath("$.completedAt").value("2026-11-02T10:01:00+09:00"))
                .andExpect(jsonPath("$.title").value("청년 월세 공고"))
                .andExpect(jsonPath("$.documentStatistics.pageCount").value(5))
                .andExpect(jsonPath("$.documentStatistics.tableCount").isEmpty())
                .andExpect(jsonPath("$.fields.periods[0].itemId").value(11))
                .andExpect(jsonPath("$.fields.periods[0].normalizedValue.dateType").value("exact_date"))
                .andExpect(jsonPath("$.fields.periods[0].sourceLocation.locatorType").value("pdf_text"))
                .andExpect(jsonPath("$.fields.periods[0].editedValue").isEmpty())
                .andExpect(jsonPath("$.fields.periods[0].confirmedAt").isEmpty())
                .andExpect(jsonPath("$.fields.eligibilityConditions").isArray())
                .andExpect(jsonPath("$.fields.finalDeadlines").isArray())
                .andExpect(jsonPath("$.fields.requiredDocuments").isArray())
                .andExpect(jsonPath("$.fields.applicationMethods").isArray())
                .andExpect(jsonPath("$.fields.requiredActions").isArray());
    }

    @Test
    void unfinishedJobReturns409() throws Exception {
        when(analysisResultService.getResult(1L, 123L))
                .thenThrow(new BusinessException(AnalysisErrorCode.RESULT_NOT_READY));

        mockMvc.perform(get("/api/analysis-jobs/123/result"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESULT_NOT_READY"));
    }

    @Test
    void invalidJobIdReturns400() throws Exception {
        mockMvc.perform(get("/api/analysis-jobs/abc/result"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(analysisResultService);
    }

    @Test
    void sentFieldsAreDistinguishedFromMissingFields() throws Exception {
        UpdateAnalysisItemRequest onlyExcluded = patchAndCapture("{\"excluded\": true}");
        assertThat(onlyExcluded.excludedSent()).isTrue();
        assertThat(onlyExcluded.getExcluded().booleanValue()).isTrue();
        assertThat(onlyExcluded.editedValueSent()).isFalse();

        UpdateAnalysisItemRequest cancelEdit = patchAndCapture("{\"editedValue\": null}");
        assertThat(cancelEdit.editedValueSent()).isTrue();
        assertThat(cancelEdit.getEditedValue() == null || cancelEdit.getEditedValue().isNull()).isTrue();
        assertThat(cancelEdit.excludedSent()).isFalse();
    }

    @Test
    void malformedBodyReturns400() throws Exception {
        mockMvc.perform(patch("/api/analysis-items/11").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(patch("/api/analysis-items/11"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(analysisResultService);
    }

    @Test
    void confirmReturnsConfirmedIds() throws Exception {
        when(analysisConfirmService.confirm(1L, 123L, List.of(11L, 12L)))
                .thenReturn(new ConfirmAnalysisItemsResponse(List.of(11L, 12L), 0));

        mockMvc.perform(post("/api/analysis-jobs/123/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemIds\": [11, 12]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedItemIds[0]").value(11))
                .andExpect(jsonPath("$.confirmedItemIds[1]").value(12))
                .andExpect(jsonPath("$.pendingChangeCount").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"itemIds\": []}", "{\"itemIds\": null}", "{\"itemIds\": [null]}", "{\"itemIds\": [0]}",
            "{\"itemIds\": [\"a\"]}", "{\"itemIds\": 11}", "not json"})
    void invalidConfirmRequestReturns400(String body) throws Exception {
        mockMvc.perform(post("/api/analysis-jobs/123/confirm").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(analysisConfirmService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ITEM_HAS_NO_VALUE", "RESULT_NOT_READY"})
    void confirmConflictReturns409(String code) throws Exception {
        when(analysisConfirmService.confirm(1L, 123L, List.of(11L)))
                .thenThrow(new BusinessException(AnalysisErrorCode.valueOf(code)));

        mockMvc.perform(post("/api/analysis-jobs/123/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemIds\": [11]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(code));
    }

    private UpdateAnalysisItemRequest patchAndCapture(String body) throws Exception {
        when(analysisResultService.updateItem(eq(1L), eq(11L), any())).thenReturn(item());

        mockMvc.perform(patch("/api/analysis-items/11").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemId").value(11));

        ArgumentCaptor<UpdateAnalysisItemRequest> request = ArgumentCaptor.forClass(UpdateAnalysisItemRequest.class);
        verify(analysisResultService, atLeastOnce()).updateItem(eq(1L), eq(11L), request.capture());
        return request.getValue();
    }

    private AnalysisItemResponse item() {
        return new AnalysisItemResponse(
                11L, AnalysisItemStatus.PRESENT, "2026년 11월 10일까지",
                null,
                jsonMapper.readTree("{\"dateType\":\"exact_date\",\"startIso\":\"2026-11-10\"}"),
                "신청은 2026년 11월 10일까지 가능합니다.",
                jsonMapper.readTree("{\"locatorType\":\"pdf_text\",\"page\":1}"),
                false, List.of(), null, null, false, ConfirmationStatus.DRAFT, null, null);
    }
}
