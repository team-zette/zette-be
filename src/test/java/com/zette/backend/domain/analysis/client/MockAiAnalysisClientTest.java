package com.zette.backend.domain.analysis.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.RequestContext;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class MockAiAnalysisClientTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final MockAiAnalysisClient client = new MockAiAnalysisClient(jsonMapper, Duration.ZERO);

    @Test
    void successEchoesRequestContext() {
        AiAnalysisResponse response = analyze("notice.pdf", Duration.ofMinutes(3));

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.requestContext()).isEqualTo(new RequestContext("123", "456"));
        assertThat(response.analysisResult().fields()).hasSize(6);
        assertThat(response.documentTitle()).isEqualTo("2026년 청년 월세 지원사업 참여자 모집 공고");
        assertThat(response.executionMetadata().documentStatistics().pageCount()).isEqualTo(5);
        assertThat(response.executionMetadata().documentStatistics().tableCount()).isNull();
    }

    @Test
    void titleCanBeOmittedByFileName() {
        AiAnalysisResponse response = analyze("mock-no-title.pdf", Duration.ofMinutes(3));

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.documentTitle()).isNull();
    }

    @Test
    void failureIsSelectedByFileName() {
        AiAnalysisResponse response = analyze("mock-fail-parsing.pdf", Duration.ofMinutes(3));

        assertThat(response.isFailure()).isTrue();
        assertThat(response.error().code()).isEqualTo("PARSING_FAILED");
        assertThat(response.error().requiresReupload()).isTrue();
    }

    @Test
    void waitsNoLongerThanDeadline() {
        assertThatThrownBy(() -> analyze("mock-no-response.pdf", Duration.ofMillis(100)))
                .isInstanceOfSatisfying(AiIntegrationException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_TIMEOUT));
    }

    @Test
    void deadlineAlreadyPassedIsTimeout() {
        assertThatThrownBy(() -> analyze("notice.pdf", Duration.ofMillis(-100)))
                .isInstanceOfSatisfying(AiIntegrationException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_TIMEOUT));
    }

    @Test
    void requestMetadataIsSnakeCaseWithoutFileName() {
        JsonNode json = jsonMapper.valueToTree(request("notice.pdf", Duration.ofMinutes(3)));

        assertThat(json.propertyNames()).containsExactlyInAnyOrder(
                "analysis_job_id", "attempt_id", "requested_at", "result_schema_version", "language", "timezone",
                "deadline_at");
        assertThat(json.get("analysis_job_id").isString()).isTrue();
    }

    private AiAnalysisResponse analyze(String fileName, Duration remaining) {
        return client.analyze(request(fileName, remaining), Path.of("unused"));
    }

    private AiAnalysisRequest request(String fileName, Duration remaining) {
        OffsetDateTime now = OffsetDateTime.now();
        return new AiAnalysisRequest("123", "456", now, "1.0.0", "ko", "Asia/Seoul", now.plus(remaining), fileName);
    }
}
