package com.zette.backend.domain.analysis.controller;

import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisProcessingStage;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse.Counts;
import com.zette.backend.domain.analysis.service.AnalysisJobListFilter;
import com.zette.backend.domain.analysis.service.AnalysisJobListService;
import com.zette.backend.domain.analysis.service.AnalysisJobService;
import com.zette.backend.domain.analysis.service.AnalysisUploadValidator;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.exception.ServiceBusyException;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

@ActiveProfiles("local")
@WebMvcTest(AnalysisJobController.class)
@Import({AnalysisUploadValidator.class, MockMvcTestSecurityConfig.class})
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class AnalysisJobControllerTest {

    private static final String URL = "/api/analysis-jobs";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnalysisJobService analysisJobService;

    @MockitoBean
    private AnalysisJobListService analysisJobListService;

    @ParameterizedTest
    @ValueSource(strings = {"a.pdf", "a.hwp", "a.docx", "a.jpg", "a.jpeg", "a.png", "공고문.v2.PDF"})
    void supportedFileIsAccepted(String fileName) throws Exception {
        when(analysisJobService.createJob(eq(1L), any())).thenReturn(new CreateAnalysisJobResponse(
                123L, AnalysisJobStatus.PROCESSING, fileName, OffsetDateTime.parse("2026-11-02T10:00:00+09:00")));

        mockMvc.perform(multipart(URL).file(file("file", fileName)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(123))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.fileName").value(fileName))
                .andExpect(jsonPath("$.createdAt").value("2026-11-02T10:00:00+09:00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.hwpx", "a.txt", "pdf", "a.pdf.exe", "a."})
    void unsupportedFileIsRejected(String fileName) throws Exception {
        expectUploadError(multipart(URL).file(file("file", fileName)), 415, "UNSUPPORTED_FILE_TYPE");
    }

    @Test
    void missingFileIsRejected() throws Exception {
        expectUploadError(multipart(URL), 400, "FILE_REQUIRED");
        expectUploadError(multipart(URL).file(file("other", "a.pdf")), 400, "FILE_REQUIRED");
    }

    @Test
    void emptyFileIsRejected() throws Exception {
        expectUploadError(
                multipart(URL).file(new MockMultipartFile("file", "a.pdf", null, new byte[0])), 400, "FILE_REQUIRED");
    }

    @Test
    void multipleFilesAreRejected() throws Exception {
        expectUploadError(
                multipart(URL).file(file("file", "a.pdf")).file(file("file", "b.pdf")),
                400,
                "MULTIPLE_FILES_NOT_ALLOWED");
        expectUploadError(
                multipart(URL).file(file("file", "a.pdf")).file(file("other", "b.pdf")),
                400,
                "MULTIPLE_FILES_NOT_ALLOWED");
    }

    @Test
    void missingFileNameIsRejected() throws Exception {
        expectUploadError(multipart(URL).file(file("file", "  ")), 400, "FILENAME_REQUIRED");
        // filename이 없는 파트는 일반 폼 값으로 들어온다.
        expectUploadError(multipart(URL).param("file", "content"), 400, "FILENAME_REQUIRED");
    }

    @Test
    void tooLongFileNameIsRejected() throws Exception {
        expectUploadError(multipart(URL).file(file("file", "a".repeat(252) + ".pdf")), 400, "INVALID_REQUEST");
    }

    @Test
    void busyServerReturns503WithRetryAfter() throws Exception {
        when(analysisJobService.createJob(eq(1L), any()))
                .thenThrow(new ServiceBusyException(AnalysisErrorCode.ANALYSIS_BUSY, Duration.ofSeconds(30)));

        mockMvc.perform(multipart(URL).file(file("file", "a.pdf")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.code").value("ANALYSIS_BUSY"));
    }

    @Test
    void listUsesDefaultParameters() throws Exception {
        when(analysisJobListService.getJobs(1L, AnalysisJobListFilter.ALL, null, 0, 20))
                .thenReturn(new AnalysisJobListResponse(List.of(), 0, 20, 0, new Counts(0, 0, 0, 0, 0)));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.counts.unconfirmed").value(0));

        verify(analysisJobListService).getJobs(1L, AnalysisJobListFilter.ALL, null, 0, 20);
    }

    @Test
    void listPassesFilterAndKeyword() throws Exception {
        when(analysisJobListService.getJobs(1L, AnalysisJobListFilter.UNCONFIRMED, "월세", 1, 10))
                .thenReturn(new AnalysisJobListResponse(List.of(), 1, 10, 0, new Counts(0, 0, 0, 0, 0)));

        mockMvc.perform(get(URL).param("filter", "UNCONFIRMED").param("keyword", "월세")
                        .param("page", "1").param("size", "10"))
                .andExpect(status().isOk());

        verify(analysisJobListService).getJobs(1L, AnalysisJobListFilter.UNCONFIRMED, "월세", 1, 10);
    }

    @Test
    void unknownFilterReturns400() throws Exception {
        mockMvc.perform(get(URL).param("filter", "DONE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(analysisJobListService);
    }

    @Test
    void jobStatusIncludesProcessingStage() throws Exception {
        when(analysisJobService.getJob(eq(1L), any(Long.class))).thenReturn(new AnalysisJobResponse(
                123L, AnalysisJobStatus.PROCESSING, AnalysisProcessingStage.QUEUED, "a.pdf", null,
                OffsetDateTime.parse("2026-11-02T10:00:00+09:00"), null, null));

        mockMvc.perform(get(URL + "/{jobId}", 123))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.processingStage").value("QUEUED"));
    }

    @Test
    void missingJobIsReturnedAs404() throws Exception {
        when(analysisJobService.getJob(eq(1L), any(Long.class)))
                .thenThrow(new BusinessException(CommonErrorCode.NOT_FOUND));

        mockMvc.perform(get(URL + "/{jobId}", 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete(URL + "/{jobId}", 123))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(analysisJobService).deleteJob(1L, 123L);
    }

    @Test
    void deletingProcessingJobReturns409() throws Exception {
        doThrow(new BusinessException(AnalysisErrorCode.ANALYSIS_IN_PROGRESS))
                .when(analysisJobService).deleteJob(1L, 123L);

        mockMvc.perform(delete(URL + "/{jobId}", 123))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_IN_PROGRESS"))
                .andExpect(jsonPath("$.message").value("분석 중인 문서는 삭제할 수 없습니다. 분석이 끝난 뒤 다시 시도해 주세요."));
    }

    @Test
    void deletingMissingJobReturns404() throws Exception {
        doThrow(new BusinessException(CommonErrorCode.NOT_FOUND)).when(analysisJobService).deleteJob(1L, 999L);

        mockMvc.perform(delete(URL + "/{jobId}", 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void invalidJobIdOnDeleteReturns400() throws Exception {
        mockMvc.perform(delete(URL + "/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private void expectUploadError(AbstractMockHttpServletRequestBuilder<?> request, int status, String code)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
        verifyNoInteractions(analysisJobService);
    }

    private MockMultipartFile file(String partName, String fileName) {
        return new MockMultipartFile(partName, fileName, null, "content".getBytes());
    }
}
