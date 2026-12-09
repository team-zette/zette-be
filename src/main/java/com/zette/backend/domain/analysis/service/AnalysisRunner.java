package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.client.AiAnalysisClient;
import com.zette.backend.domain.analysis.client.AiIntegrationErrorCode;
import com.zette.backend.domain.analysis.client.AiIntegrationException;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.RequestContext;
import com.zette.backend.domain.analysis.entity.AnalysisFailure;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.service.AnalysisRecorder.StartedAttempt;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 작업 1건을 분석하고 결과를 저장한다. 재시도는 하지 않는다.
 * 로그에는 ID와 오류 종류만 남긴다. (예외 메시지에 원문이나 파일명이 섞일 수 있다.)
 */
@Component
public class AnalysisRunner {

    private static final Logger log = LoggerFactory.getLogger(AnalysisRunner.class);

    private static final String RESULT_SCHEMA_VERSION = "1.0.0";
    private static final String LANGUAGE = "ko";
    private static final ZoneId TIME_ZONE = ZoneId.of("Asia/Seoul");

    private final AiAnalysisClient aiAnalysisClient;
    private final AnalysisRecorder recorder;
    private final AnalysisResultMapper resultMapper;
    private final AnalysisFileStorage fileStorage;

    public AnalysisRunner(
            AiAnalysisClient aiAnalysisClient,
            AnalysisRecorder recorder,
            AnalysisResultMapper resultMapper,
            AnalysisFileStorage fileStorage) {
        this.aiAnalysisClient = aiAnalysisClient;
        this.recorder = recorder;
        this.resultMapper = resultMapper;
        this.fileStorage = fileStorage;
    }

    public void run(long jobId) {
        try {
            recorder.start(jobId, RESULT_SCHEMA_VERSION).ifPresent(attempt -> analyze(jobId, attempt));
        } catch (RuntimeException exception) {
            // 종료를 기록하지 못한 작업은 AnalysisTimeoutScheduler가 마감 뒤에 정리한다.
            log.error("분석 종료를 기록하지 못했습니다. jobId={} error={}", jobId, exception.getClass().getName());
        } finally {
            fileStorage.delete(jobId);
        }
    }

    private void analyze(long jobId, StartedAttempt attempt) {
        AiAnalysisResponse response;
        List<AnalysisItem> items;
        try {
            response = call(jobId, attempt);
            if (response.isFailure()) {
                log.info("AI 분석 실패. jobId={} attemptId={} code={}",
                        jobId, attempt.attemptId(), response.error().code());
                recorder.fail(
                        jobId,
                        attempt.attemptId(),
                        AnalysisFailure.fromAi(response.error()),
                        response.executionMetadata());
                return;
            }
            items = resultMapper.toItems(jobId, response, Instant.now());
        } catch (AiIntegrationException exception) {
            failIntegration(jobId, attempt, exception.errorCode());
            return;
        }

        boolean saved;
        try {
            saved = recorder.succeed(
                    jobId, attempt.attemptId(), items, response.documentTitle(), response.executionMetadata());
        } catch (RuntimeException exception) {
            log.error("분석 결과 저장 실패. jobId={} error={}", jobId, exception.getClass().getName());
            failIntegration(jobId, attempt, AiIntegrationErrorCode.RESULT_SAVE_FAILED);
            return;
        }
        log.info("분석 종료. jobId={} attemptId={} saved={}", jobId, attempt.attemptId(), saved);
    }

    private AiAnalysisResponse call(long jobId, StartedAttempt attempt) {
        AiAnalysisRequest request = new AiAnalysisRequest(
                String.valueOf(jobId),
                String.valueOf(attempt.attemptId()),
                OffsetDateTime.now(TIME_ZONE),
                RESULT_SCHEMA_VERSION,
                LANGUAGE,
                TIME_ZONE.getId(),
                attempt.deadlineAt().atZone(TIME_ZONE).toOffsetDateTime(),
                attempt.fileName());

        AiAnalysisResponse response;
        try {
            response = aiAnalysisClient.analyze(request, fileStorage.pathOf(jobId));
        } catch (AiIntegrationException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            log.error("AI 호출 실패. jobId={} error={}", jobId, exception.getClass().getName());
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_FAILED);
        }
        validate(request, response);
        return response;
    }

    private void validate(AiAnalysisRequest request, AiAnalysisResponse response) {
        boolean readable = response != null
                && response.requestContext() != null
                && RESULT_SCHEMA_VERSION.equals(response.resultSchemaVersion())
                && (response.isSuccess() || (response.isFailure() && response.error() != null));
        if (!readable) {
            throw new AiIntegrationException(AiIntegrationErrorCode.INVALID_RESPONSE);
        }
        RequestContext expected = new RequestContext(request.analysisJobId(), request.attemptId());
        if (!expected.equals(response.requestContext())) {
            throw new AiIntegrationException(AiIntegrationErrorCode.REQUEST_CONTEXT_MISMATCH);
        }
    }

    private void failIntegration(long jobId, StartedAttempt attempt, AiIntegrationErrorCode errorCode) {
        log.warn("AI 연동 오류. jobId={} attemptId={} code={}", jobId, attempt.attemptId(), errorCode);
        recorder.fail(jobId, attempt.attemptId(), AnalysisFailure.fromIntegration(errorCode), null);
    }
}
