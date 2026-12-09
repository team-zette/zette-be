package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.analysis.client.AiAnalysisClient;
import com.zette.backend.domain.analysis.client.AiIntegrationErrorCode;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.RequestContext;
import com.zette.backend.domain.analysis.entity.AnalysisFailure;
import com.zette.backend.domain.analysis.service.AnalysisRecorder.StartedAttempt;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AnalysisRunnerTest {

    private static final long JOB_ID = 10L;
    private static final long ATTEMPT_ID = 20L;

    @Mock
    private AiAnalysisClient client;

    @Mock
    private AnalysisRecorder recorder;

    @Mock
    private AnalysisResultMapper resultMapper;

    @Mock
    private AnalysisFileStorage fileStorage;

    @InjectMocks
    private AnalysisRunner runner;

    @AfterEach
    void fileIsAlwaysDeleted() {
        verify(fileStorage).delete(JOB_ID);
    }

    @Test
    void finishedOrExpiredJobIsNotSentToAi() {
        when(recorder.start(eq(JOB_ID), any())).thenReturn(Optional.empty());

        runner.run(JOB_ID);

        verifyNoInteractions(client);
    }

    @Test
    void responseForAnotherAttemptIsRejected() {
        started();
        when(client.analyze(any(), any())).thenReturn(success("10", "99"));

        runner.run(JOB_ID);

        assertThat(recordedIntegrationError()).isEqualTo(AiIntegrationErrorCode.REQUEST_CONTEXT_MISMATCH.name());
    }

    @Test
    void unexpectedClientErrorIsRecorded() {
        started();
        when(client.analyze(any(), any())).thenThrow(new IllegalStateException("test"));

        runner.run(JOB_ID);

        assertThat(recordedIntegrationError()).isEqualTo(AiIntegrationErrorCode.CALL_FAILED.name());
    }

    @Test
    void missingResponseIsRecorded() {
        started();
        when(client.analyze(any(), any())).thenReturn(null);

        runner.run(JOB_ID);

        assertThat(recordedIntegrationError()).isEqualTo(AiIntegrationErrorCode.INVALID_RESPONSE.name());
    }

    @Test
    void saveFailureIsRecorded() {
        started();
        when(client.analyze(any(), any())).thenReturn(success("10", "20"));
        when(resultMapper.toItems(anyLong(), any(), any())).thenReturn(List.of());
        when(recorder.succeed(anyLong(), anyLong(), any(), any(), any())).thenThrow(new IllegalStateException("test"));

        runner.run(JOB_ID);

        assertThat(recordedIntegrationError()).isEqualTo(AiIntegrationErrorCode.RESULT_SAVE_FAILED.name());
    }

    @Test
    void recorderFailureDoesNotEscape() {
        started();
        when(client.analyze(any(), any())).thenReturn(null);
        doThrow(new IllegalStateException("test")).when(recorder).fail(anyLong(), anyLong(), any(), any());

        assertThatCode(() -> runner.run(JOB_ID)).doesNotThrowAnyException();
    }

    private void started() {
        when(recorder.start(eq(JOB_ID), any())).thenReturn(
                Optional.of(new StartedAttempt(ATTEMPT_ID, "a.pdf", Instant.now().plusSeconds(180))));
    }

    private AiAnalysisResponse success(String jobId, String attemptId) {
        return new AiAnalysisResponse(
                "1.0.0", "success", null, new RequestContext(jobId, attemptId), null, null, null);
    }

    private String recordedIntegrationError() {
        ArgumentCaptor<AnalysisFailure> failure = ArgumentCaptor.forClass(AnalysisFailure.class);
        verify(recorder).fail(eq(JOB_ID), eq(ATTEMPT_ID), failure.capture(), any());
        return failure.getValue().integrationErrorCode();
    }
}
