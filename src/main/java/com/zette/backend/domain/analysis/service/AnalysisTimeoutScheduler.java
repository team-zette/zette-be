package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 대기 중이거나 서버 재시작으로 멈춘 작업을 마감 뒤에 시간초과로 끝내고, 남은 임시 파일을 지운다. */
@Component
public class AnalysisTimeoutScheduler {

    private static final Logger log = LoggerFactory.getLogger(AnalysisTimeoutScheduler.class);

    /** 분석 제한 3분이 지나면 원본은 필요 없다. 여유를 두고 지운다. */
    private static final Duration FILE_RETENTION = Duration.ofMinutes(10);

    private final AnalysisJobRepository jobRepository;
    private final AnalysisRecorder recorder;
    private final AnalysisFileStorage fileStorage;

    public AnalysisTimeoutScheduler(
            AnalysisJobRepository jobRepository, AnalysisRecorder recorder, AnalysisFileStorage fileStorage) {
        this.jobRepository = jobRepository;
        this.recorder = recorder;
        this.fileStorage = fileStorage;
    }

    @Scheduled(fixedDelayString = "${zette.analysis.timeout-check-interval}")
    public void cleanUp() {
        Instant now = Instant.now();
        for (Long jobId : jobRepository.findIdsByStatusAndDeadlineReached(AnalysisJobStatus.PROCESSING, now)) {
            try {
                recorder.timeOutIfExpired(jobId);
                fileStorage.delete(jobId);
            } catch (RuntimeException exception) {
                log.error("시간초과 처리 실패. jobId={} error={}", jobId, exception.getClass().getName());
            }
        }
        fileStorage.deleteOlderThan(now.minus(FILE_RETENTION));
    }
}
