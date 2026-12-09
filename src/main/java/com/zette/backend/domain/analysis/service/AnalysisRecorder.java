package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.ExecutionMetadata;
import com.zette.backend.domain.analysis.entity.AnalysisAttempt;
import com.zette.backend.domain.analysis.entity.AnalysisAttemptStatus;
import com.zette.backend.domain.analysis.entity.AnalysisFailure;
import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisStat;
import com.zette.backend.domain.analysis.entity.ReuploadGuide;
import com.zette.backend.domain.analysis.repository.AnalysisAttemptRepository;
import com.zette.backend.domain.analysis.repository.AnalysisItemRepository;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.analysis.repository.AnalysisStatRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 분석의 시작과 종료를 DB에 기록한다. AI 호출은 이 클래스의 트랜잭션 밖에서 한다.
 *
 * <p>종료는 작업 행을 잠근 뒤 처리 중인지, 최신 시도인지, 마감 전인지 확인하고 반영한다.
 * 이미 끝난 작업이나 최신이 아닌 시도의 늦은 응답은 버린다.
 */
@Service
public class AnalysisRecorder {

    private final AnalysisJobRepository jobRepository;
    private final AnalysisAttemptRepository attemptRepository;
    private final AnalysisItemRepository itemRepository;
    private final AnalysisStatRepository statRepository;

    public AnalysisRecorder(
            AnalysisJobRepository jobRepository,
            AnalysisAttemptRepository attemptRepository,
            AnalysisItemRepository itemRepository,
            AnalysisStatRepository statRepository) {
        this.jobRepository = jobRepository;
        this.attemptRepository = attemptRepository;
        this.itemRepository = itemRepository;
        this.statRepository = statRepository;
    }

    /** 시도를 만든다. 작업이 이미 끝났거나 기다리는 동안 마감이 지났으면 비어 있다. */
    @Transactional
    public Optional<StartedAttempt> start(long jobId, String resultSchemaVersion) {
        Instant now = Instant.now();
        AnalysisJob job = findProcessingJob(jobId).orElse(null);
        if (job == null) {
            return Optional.empty();
        }
        if (job.isExpired(now)) {
            finishAsTimedOut(job, null, now);
            return Optional.empty();
        }
        int attemptNo = latestAttempt(jobId).map(AnalysisAttempt::getAttemptNo).orElse(0) + 1;
        AnalysisAttempt attempt =
                attemptRepository.save(AnalysisAttempt.start(jobId, attemptNo, resultSchemaVersion, now));
        return Optional.of(new StartedAttempt(attempt.getId(), job.getFileName(), job.getDeadlineAt()));
    }

    /** @return 결과를 반영했으면 true. 늦은 응답이라 버렸거나 시간초과로 끝냈으면 false */
    @Transactional
    public boolean succeed(
            long jobId, long attemptId, List<AnalysisItem> items, String documentTitle, ExecutionMetadata metadata) {
        Instant now = Instant.now();
        AnalysisJob job = findProcessingJob(jobId).orElse(null);
        AnalysisAttempt attempt = job == null ? null : findRunningAttempt(jobId, attemptId).orElse(null);
        if (attempt == null) {
            return false;
        }
        attempt.recordMetadata(metadata);
        if (job.isExpired(now)) {
            finishAsTimedOut(job, attempt, now);
            return false;
        }
        itemRepository.saveAll(items);
        attempt.finish(AnalysisAttemptStatus.SUCCEEDED, now);
        job.recordDocument(documentTitle, metadata == null ? null : metadata.documentStatistics());
        job.succeed(now);
        statRepository.save(AnalysisStat.of(job));
        return true;
    }

    @Transactional
    public void fail(long jobId, long attemptId, AnalysisFailure failure, ExecutionMetadata metadata) {
        Instant now = Instant.now();
        AnalysisJob job = findProcessingJob(jobId).orElse(null);
        AnalysisAttempt attempt = job == null ? null : findRunningAttempt(jobId, attemptId).orElse(null);
        if (attempt == null) {
            return;
        }
        attempt.recordMetadata(metadata);
        attempt.recordFailure(failure);
        if (job.isExpired(now)) {
            finishAsTimedOut(job, attempt, now);
            return;
        }
        job.fail(failure.failureCode(), failure.reuploadGuide(), now);
        attempt.finish(
                failure.failureCode() == AnalysisFailureCode.ANALYSIS_TIMED_OUT
                        ? AnalysisAttemptStatus.TIMED_OUT
                        : AnalysisAttemptStatus.FAILED,
                now);
        statRepository.save(AnalysisStat.of(job));
    }

    /** 마감이 지났는데 끝나지 않은 작업을 시간초과로 끝낸다. */
    @Transactional
    public void timeOutIfExpired(long jobId) {
        Instant now = Instant.now();
        findProcessingJob(jobId)
                .filter(job -> job.isExpired(now))
                .ifPresent(job -> finishAsTimedOut(
                        job,
                        latestAttempt(jobId)
                                .filter(attempt -> attempt.getStatus() == AnalysisAttemptStatus.RUNNING)
                                .orElse(null),
                        now));
    }

    private void finishAsTimedOut(AnalysisJob job, AnalysisAttempt runningAttempt, Instant now) {
        job.fail(AnalysisFailureCode.ANALYSIS_TIMED_OUT, ReuploadGuide.RETRY_SAME_FILE, now);
        if (runningAttempt != null) {
            runningAttempt.finish(AnalysisAttemptStatus.TIMED_OUT, now);
        }
        statRepository.save(AnalysisStat.of(job));
    }

    private Optional<AnalysisJob> findProcessingJob(long jobId) {
        return jobRepository.findByIdForUpdate(jobId).filter(AnalysisJob::isProcessing);
    }

    private Optional<AnalysisAttempt> findRunningAttempt(long jobId, long attemptId) {
        return latestAttempt(jobId)
                .filter(attempt -> attempt.getId() == attemptId)
                .filter(attempt -> attempt.getStatus() == AnalysisAttemptStatus.RUNNING);
    }

    private Optional<AnalysisAttempt> latestAttempt(long jobId) {
        return attemptRepository.findTopByJobIdOrderByAttemptNoDesc(jobId);
    }

    public record StartedAttempt(long attemptId, String fileName, Instant deadlineAt) {
    }
}
