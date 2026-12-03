package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.zette.backend.domain.analysis.config.AnalysisProperties;
import com.zette.backend.global.exception.ServiceBusyException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AnalysisExecutorTest {

    private final AnalysisRunner runner = mock(AnalysisRunner.class);
    private final AnalysisExecutor executor =
            new AnalysisExecutor(runner, new AnalysisProperties(1, 2, Duration.ofSeconds(30), Path.of("unused")));

    @AfterEach
    void tearDown() throws InterruptedException {
        executor.shutdown();
    }

    @Test
    void runsOneAtATimeAndRejectsFourthJob() throws Exception {
        Semaphore started = new Semaphore(0);
        Semaphore finish = new Semaphore(0);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        doAnswer(invocation -> {
            maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            started.release();
            finish.acquire();
            running.decrementAndGet();
            return null;
        }).when(runner).run(anyLong());

        for (long jobId = 1; jobId <= 3; jobId++) {
            executor.reserve();
            executor.submit(jobId);
        }
        assertThat(started.tryAcquire(5, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(executor::reserve)
                .isInstanceOfSatisfying(ServiceBusyException.class, exception ->
                        assertThat(exception.retryAfter()).isEqualTo(Duration.ofSeconds(30)));

        finish.release(3);
        assertThat(started.tryAcquire(2, 5, TimeUnit.SECONDS)).isTrue();
        assertThat(maxRunning).hasValue(1);
    }

    @Test
    void slotIsReturnedEvenWhenRunnerThrows() throws Exception {
        Semaphore started = new Semaphore(0);
        doAnswer(invocation -> {
            started.release();
            throw new IllegalStateException("test");
        }).when(runner).run(anyLong());

        // 자리(3개)보다 많이 실행해도 매번 반납되므로 끝까지 실행된다.
        for (long jobId = 1; jobId <= 5; jobId++) {
            reserveWithin5Seconds();
            executor.submit(jobId);
        }

        assertThat(started.tryAcquire(5, 5, TimeUnit.SECONDS)).isTrue();
    }

    private void reserveWithin5Seconds() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            try {
                executor.reserve();
                return;
            } catch (ServiceBusyException exception) {
                Thread.sleep(50);
            }
        }
        throw new AssertionError("자리가 반납되지 않았습니다.");
    }
}
