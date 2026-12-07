package com.zette.backend.domain.analysis.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 분석 실행 설정.
 *
 * @param concurrency 동시에 실행하는 분석 수
 * @param queueCapacity 실행을 기다릴 수 있는 분석 수. 넘으면 {@code 503 ANALYSIS_BUSY}
 * @param retryAfter 혼잡할 때 {@code Retry-After} 헤더로 안내하는 시간
 * @param tempDir 업로드 원본을 분석이 끝날 때까지 두는 폴더
 */
@ConfigurationProperties("zette.analysis")
public record AnalysisProperties(int concurrency, int queueCapacity, Duration retryAfter, Path tempDir) {

    public AnalysisProperties {
        if (concurrency < 1 || queueCapacity < 0) {
            throw new IllegalArgumentException("zette.analysis.concurrency는 1 이상, queue-capacity는 0 이상이어야 합니다.");
        }
    }
}
