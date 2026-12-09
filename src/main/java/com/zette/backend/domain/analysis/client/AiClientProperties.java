package com.zette.backend.domain.analysis.client;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 분석 서버 설정.
 *
 * @param mode {@code mock}(목업, 기본값) 또는 {@code http}(실제 AI 서버)
 * @param baseUrl AI 서버 주소. {@code http}일 때만 쓴다.
 * @param connectTimeout 연결 제한 시간. 응답 대기 시간은 작업 마감(deadline_at)까지 남은 시간이다.
 */
@ConfigurationProperties("zette.ai")
public record AiClientProperties(String mode, URI baseUrl, Duration connectTimeout) {
}
