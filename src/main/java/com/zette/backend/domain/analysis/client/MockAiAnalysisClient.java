package com.zette.backend.domain.analysis.client;

import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.AiError;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.RequestContext;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 서버가 생기기 전까지 로컬에서 쓰는 목업. 문서 내용은 읽지 않고 정해진 결과를 돌려준다.
 *
 * <p>파일명으로 동작을 고른다.
 * <ul>
 *   <li>{@code mock-fail-parsing.pdf}: 실패. {@code parsing} 자리에 input_validation, ocr, inference,
 *       output_validation, internal, timeout을 쓸 수 있다.
 *   <li>{@code mock-slow.pdf}: 20초 뒤 성공 (혼잡 확인용)
 *   <li>{@code mock-no-title.pdf}: 공고 제목 없이 성공 (파일명 대체 표시 확인용)
 *   <li>{@code mock-no-response.pdf}: 마감까지 응답하지 않음
 *   <li>그 밖의 이름: 2초 뒤 성공
 * </ul>
 */
@Profile("local")
@ConditionalOnProperty(name = "zette.ai.mode", havingValue = "mock", matchIfMissing = true)
@Component
public class MockAiAnalysisClient implements AiAnalysisClient {

    private static final Pattern FAILURE_FILE_NAME =
            Pattern.compile("mock-fail-(input_validation|parsing|ocr|inference|output_validation|internal|timeout)");
    private static final Set<String> REUPLOAD_CATEGORIES = Set.of("input_validation", "parsing", "ocr");
    private static final Duration SLOW_DELAY = Duration.ofSeconds(20);

    private final AiAnalysisResponse successTemplate;
    private final Duration defaultDelay;

    @Autowired
    public MockAiAnalysisClient(JsonMapper jsonMapper) {
        this(jsonMapper, Duration.ofSeconds(2));
    }

    MockAiAnalysisClient(JsonMapper jsonMapper, Duration defaultDelay) {
        this.defaultDelay = defaultDelay;
        try (InputStream json = new ClassPathResource("mock/ai-analysis-success.json").getInputStream()) {
            this.successTemplate = jsonMapper.readValue(json, AiAnalysisResponse.class);
        } catch (IOException exception) {
            throw new IllegalStateException("목업 AI 응답을 읽을 수 없습니다.", exception);
        }
    }

    @Override
    public AiAnalysisResponse analyze(AiAnalysisRequest request, Path file) {
        Instant deadline = request.deadlineAt().toInstant();
        if (request.fileName().contains("mock-no-response")) {
            waitFor(Duration.between(Instant.now(), deadline).plusMillis(1), deadline);
        }
        waitFor(request.fileName().contains("mock-slow") ? SLOW_DELAY : defaultDelay, deadline);

        RequestContext context = new RequestContext(request.analysisJobId(), request.attemptId());
        Matcher failure = FAILURE_FILE_NAME.matcher(request.fileName());
        if (failure.find()) {
            return failure(context, failure.group(1));
        }
        return new AiAnalysisResponse(
                successTemplate.resultSchemaVersion(),
                successTemplate.status(),
                request.fileName().contains("mock-no-title") ? null : successTemplate.documentTitle(),
                context,
                successTemplate.analysisResult(),
                null,
                successTemplate.executionMetadata());
    }

    private AiAnalysisResponse failure(RequestContext context, String category) {
        String code = switch (category) {
            case "internal" -> "INTERNAL_ERROR";
            case "timeout" -> "EXECUTION_TIMEOUT";
            default -> category.toUpperCase(Locale.ROOT) + "_FAILED";
        };
        boolean requiresReupload = REUPLOAD_CATEGORIES.contains(category);
        return new AiAnalysisResponse(
                successTemplate.resultSchemaVersion(),
                "failure",
                null,
                context,
                null,
                new AiError(category, code, !requiresReupload, requiresReupload, category),
                successTemplate.executionMetadata());
    }

    private void waitFor(Duration delay, Instant deadline) {
        Duration remaining = Duration.between(Instant.now(), deadline);
        if (remaining.isNegative() || remaining.isZero()) {
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_TIMEOUT);
        }
        boolean exceedsDeadline = delay.compareTo(remaining) > 0;
        try {
            Thread.sleep(exceedsDeadline ? remaining : delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_INTERRUPTED);
        }
        if (exceedsDeadline) {
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_TIMEOUT);
        }
    }
}
