package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.config.AnalysisProperties;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.global.exception.ServiceBusyException;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/**
 * 분석을 별도 스레드에서 실행한다. 실행 중과 대기 중인 작업을 합쳐 {@code concurrency + queueCapacity}건까지만 받는다.
 *
 * <p>혼잡하면 작업을 만들지 않도록, 작업을 저장하기 전에 {@link #reserve()}로 자리를 먼저 잡는다.
 */
@Component
public class AnalysisExecutor {

    private final AnalysisRunner runner;
    private final Duration retryAfter;
    private final Semaphore slots;
    private final ExecutorService threads;

    public AnalysisExecutor(AnalysisRunner runner, AnalysisProperties properties) {
        this.runner = runner;
        this.retryAfter = properties.retryAfter();
        this.slots = new Semaphore(properties.concurrency() + properties.queueCapacity());
        this.threads = Executors.newFixedThreadPool(
                properties.concurrency(), Thread.ofPlatform().name("analysis-", 1).factory());
    }

    /** 자리를 잡는다. 이후 {@link #submit} 또는 {@link #release} 중 하나를 반드시 호출해야 한다. */
    public void reserve() {
        if (!slots.tryAcquire()) {
            throw new ServiceBusyException(AnalysisErrorCode.ANALYSIS_BUSY, retryAfter);
        }
    }

    public void release() {
        slots.release();
    }

    /** 잡아 둔 자리로 작업을 실행한다. 자리는 작업이 끝나면 반납된다. */
    public void submit(long jobId) {
        try {
            threads.execute(() -> {
                try {
                    runner.run(jobId);
                } finally {
                    release();
                }
            });
        } catch (RuntimeException exception) {
            release();
            throw exception;
        }
    }

    /** 서버를 끌 때 실행 중인 호출을 중단한다. 시작하지 못한 작업은 다음 실행 때 시간초과로 정리된다. */
    @PreDestroy
    void shutdown() throws InterruptedException {
        threads.shutdownNow();
        threads.awaitTermination(5, TimeUnit.SECONDS);
    }
}
