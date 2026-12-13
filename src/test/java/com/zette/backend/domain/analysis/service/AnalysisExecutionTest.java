package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import com.zette.backend.domain.analysis.client.AiAnalysisClient;
import com.zette.backend.domain.analysis.client.AiClientProperties;
import com.zette.backend.domain.analysis.client.HttpAiAnalysisClient;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.DocumentStatistics;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.ExecutionMetadata;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.AiError;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.AnalysisResult;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.RequestContext;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** 로컬 MySQL로 분석 1건을 끝까지 실행한다. 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest(properties = "zette.analysis.temp-dir=build/tmp/analysis-test")
@Transactional
class AnalysisExecutionTest {

    @Autowired
    private AnalysisJobService jobService;

    @Autowired
    private AnalysisRunner runner;

    @Autowired
    private AnalysisRecorder recorder;

    @Autowired
    private AnalysisTimeoutScheduler timeoutScheduler;

    @Autowired
    private AnalysisFileStorage fileStorage;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private AiAnalysisClient aiAnalysisClient;

    /** 별도 스레드는 커밋되지 않은 테스트 데이터를 볼 수 없어, 실행은 테스트에서 직접 한다. */
    @MockitoBean
    private AnalysisExecutor analysisExecutor;

    private long jobId;
    private int statsBefore;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        Long userId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jobId = jobService.createJob(userId, new MockMultipartFile("file", "a.pdf", null, "content".getBytes()))
                .jobId();
        sync();
        statsBefore = count("analysis_stats", "1 = 1");
    }

    private Runnable stopServer = () -> { };

    @AfterEach
    void fileIsDeleted() {
        stopServer.run();
        assertThat(fileStorage.pathOf(jobId)).doesNotExist();
    }

    @Test
    void successOverHttpIsSaved() throws IOException {
        String body;
        try (var json = new ClassPathResource("mock/ai-analysis-success.json").getInputStream()) {
            body = new String(json.readAllBytes(), StandardCharsets.UTF_8);
        }
        aiServerResponds(200, body);

        run();

        assertThat(job()).containsEntry("status", "SUCCEEDED")
                .containsEntry("title", "2026년 청년 월세 지원사업 참여자 모집 공고");
        assertThat(attempt()).containsEntry("status", "SUCCEEDED");
        assertThat(count("analysis_items", "job_id = " + jobId)).isEqualTo(7);
    }

    /** AI 서버가 400으로 거절하면(확장자와 실제 형식이 다름 등) 다른 파일로 다시 올리라고 안내한다. */
    @Test
    void rejectedOverHttpAsksForDifferentFile() {
        aiServerResponds(400, "{\"code\": \"REQUEST_REJECTED\", \"message\": \"파일 형식\"}");

        run();

        assertThat(job())
                .containsEntry("status", "FAILED")
                .containsEntry("failure_code", "INVALID_DOCUMENT")
                .containsEntry("reupload_guide", "USE_DIFFERENT_FILE");
        assertThat(attempt())
                .containsEntry("status", "FAILED")
                .containsEntry("integration_error_code", "REQUEST_REJECTED")
                .containsEntry("requires_reupload", true)
                .containsEntry("retryable", false);
        assertThat(newStats("FAILED")).isEqualTo(1);
    }

    @Test
    void successSavesItemsAttemptAndStat() {
        aiReturns(this::success);

        run();

        assertThat(job()).containsEntry("status", "SUCCEEDED").containsEntry("failure_code", null);
        assertThat(job().get("completed_at")).isNotNull();
        assertThat(job())
                .containsEntry("title", "2026년 청년 월세 지원사업 참여자 모집 공고")
                .containsEntry("page_count", 5)
                .containsEntry("table_count", null)
                .containsEntry("paragraph_count", 70)
                .containsEntry("ocr_page_count", 0);
        assertThat(attempt())
                .containsEntry("status", "SUCCEEDED")
                .containsEntry("attempt_no", 1)
                .containsEntry("result_schema_version", "1.0.0")
                .containsEntry("gemini_model_id", "mock")
                .containsEntry("input_tokens", 1000);
        assertThat(newStats("SUCCEEDED")).isEqualTo(1);

        List<Map<String, Object>> items = jdbcTemplate.queryForList(
                "SELECT * FROM analysis_items WHERE job_id = ? ORDER BY id", jobId);
        assertThat(items).extracting(item -> item.get("field_type") + ":" + item.get("sort_order")).containsExactly(
                "ELIGIBILITY_CONDITION:1", "PERIOD:1", "FINAL_DEADLINE:1", "REQUIRED_DOCUMENT:1",
                "REQUIRED_DOCUMENT:2", "APPLICATION_METHOD:1", "REQUIRED_ACTION:1");
        assertThat(items.get(4))
                .containsEntry("ai_item_id", "DOC-002")
                .containsEntry("item_status", "INSUFFICIENT_EVIDENCE")
                .containsEntry("normalized_value", null)
                .containsEntry("review_required", true)
                .containsEntry("confirmation_status", "DRAFT")
                .containsEntry("excluded", false);
        // 키는 camelCase로, 값은 원본 그대로 저장한다. JSON 문자열이 아니라 JSON 객체여야 경로로 읽힌다.
        assertThat(json("normalized_value", "$.dateType", "PERIOD")).isEqualTo("date_range");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT title FROM analysis_items WHERE job_id = ? AND field_type = 'PERIOD'",
                        String.class, jobId))
                .isEqualTo("월세 지원 신청 기간");
        assertThat(json("normalized_value", "$.dueDate.startIso", "REQUIRED_ACTION")).isEqualTo("2026-12-20");
        assertThat(json("normalized_value", "$.dependencyItemIds[0]", "REQUIRED_ACTION")).isEqualTo("DOC-001");
        assertThat(json("source_location", "$.locatorType", "PERIOD")).isEqualTo("pdf_text");
        assertThat(json("source_location", "$.paragraphIndex", "PERIOD")).isEqualTo("1");
        assertThat(count("analysis_items", "job_id = " + jobId + " AND JSON_TYPE(review_reasons) = 'ARRAY'"))
                .isEqualTo(7);
    }

    @ParameterizedTest
    @CsvSource({
        "input_validation, true, FAILED, INVALID_DOCUMENT, USE_DIFFERENT_FILE, FAILED",
        "parsing, true, FAILED, DOCUMENT_UNREADABLE, USE_DIFFERENT_FILE, FAILED",
        "ocr, false, FAILED, OCR_FAILED, RETRY_SAME_FILE, FAILED",
        "inference, false, FAILED, ANALYSIS_FAILED, RETRY_SAME_FILE, FAILED",
        "timeout, false, TIMED_OUT, ANALYSIS_TIMED_OUT, RETRY_SAME_FILE, TIMED_OUT"
    })
    void aiFailureIsConverted(String category, boolean requiresReupload, String status, String failureCode,
            String reuploadGuide, String attemptStatus) {
        aiReturns(request -> new AiAnalysisResponse("1.0.0", "failure", null, contextOf(request), null,
                new AiError(category, "AI_CODE", true, requiresReupload, category), null));

        run();

        assertThat(job())
                .containsEntry("status", status)
                .containsEntry("failure_code", failureCode)
                .containsEntry("reupload_guide", reuploadGuide);
        assertThat(attempt())
                .containsEntry("status", attemptStatus)
                .containsEntry("ai_error_code", "AI_CODE")
                .containsEntry("failed_stage", category)
                .containsEntry("retryable", true)
                .containsEntry("requires_reupload", requiresReupload);
        assertThat(newStats(status)).isEqualTo(1);
    }

    /** 제목·통계는 부가 정보라서 값이 이상해도 분석은 성공한다. */
    @Test
    void unusualTitleAndStatisticsDoNotFailAnalysis() {
        String longTitle = "가".repeat(300);
        aiReturns(request -> {
            AiAnalysisResponse template = template();
            ExecutionMetadata metadata = template.executionMetadata();
            return new AiAnalysisResponse(template.resultSchemaVersion(), template.status(), "  " + longTitle + "  ",
                    contextOf(request), template.analysisResult(), null,
                    new ExecutionMetadata(metadata.analysisVersion(), metadata.geminiModelId(),
                            metadata.preprocessingVersion(), metadata.inputTokens(), metadata.stageDurations(),
                            metadata.totalDurationMs(), new DocumentStatistics(-1, 3, null, 0)));
        });

        run();

        assertThat(job())
                .containsEntry("status", "SUCCEEDED")
                .containsEntry("title", "가".repeat(255))
                .containsEntry("page_count", null)
                .containsEntry("table_count", 3)
                .containsEntry("paragraph_count", null)
                .containsEntry("ocr_page_count", 0);
    }

    @Test
    void blankTitleAndMissingStatisticsAreNull() {
        aiReturns(request -> {
            AiAnalysisResponse template = template();
            return new AiAnalysisResponse(template.resultSchemaVersion(), template.status(), "   ",
                    contextOf(request), template.analysisResult(), null, null);
        });

        run();

        assertThat(job())
                .containsEntry("status", "SUCCEEDED")
                .containsEntry("title", null)
                .containsEntry("page_count", null);
    }

    @Test
    void resultWithMissingFieldIsNotSaved() {
        aiReturns(request -> new AiAnalysisResponse(
                "1.0.0", "success", null, contextOf(request), new AnalysisResult(Map.of()), null, null));

        run();

        assertThat(job()).containsEntry("status", "FAILED").containsEntry("failure_code", "ANALYSIS_FAILED");
        assertThat(attempt()).containsEntry("integration_error_code", "INVALID_RESPONSE");
        assertThat(count("analysis_items", "job_id = " + jobId)).isZero();
    }

    @Test
    void resultAfterDeadlineIsTimedOut() {
        aiReturns(request -> {
            expireJob();
            return success(request);
        });

        run();

        assertThat(job())
                .containsEntry("status", "TIMED_OUT")
                .containsEntry("failure_code", "ANALYSIS_TIMED_OUT")
                .containsEntry("reupload_guide", "RETRY_SAME_FILE");
        assertThat(attempt()).containsEntry("status", "TIMED_OUT");
        assertThat(count("analysis_items", "job_id = " + jobId)).isZero();
        assertThat(newStats("TIMED_OUT")).isEqualTo(1);
    }

    @Test
    void lateResultIsIgnoredAfterSchedulerTimedOutJob() {
        aiReturns(request -> {
            expireJob();
            timeoutScheduler.cleanUp();
            sync();
            return success(request);
        });

        run();

        assertThat(job()).containsEntry("status", "TIMED_OUT");
        assertThat(attempt()).containsEntry("status", "TIMED_OUT");
        assertThat(count("analysis_items", "job_id = " + jobId)).isZero();
        assertThat(newStats("TIMED_OUT")).isEqualTo(1);
    }

    @Test
    void resultOfOldAttemptIsIgnored() {
        aiReturns(request -> {
            recorder.start(jobId, "1.0.0");
            sync();
            return success(request);
        });

        run();

        assertThat(job()).containsEntry("status", "PROCESSING");
        assertThat(count("analysis_items", "job_id = " + jobId)).isZero();
    }

    @Test
    void jobExpiredWhileWaitingIsNotSentToAi() {
        expireJob();

        run();

        assertThat(job()).containsEntry("status", "TIMED_OUT");
        assertThat(count("analysis_attempts", "job_id = " + jobId)).isZero();
        verifyNoInteractions(aiAnalysisClient);
    }

    @Test
    void schedulerLeavesJobBeforeDeadline() {
        timeoutScheduler.cleanUp();
        sync();

        assertThat(job()).containsEntry("status", "PROCESSING");
        assertThat(fileStorage.pathOf(jobId)).exists();
        fileStorage.delete(jobId);
    }

    private void run() {
        runner.run(jobId);
        sync();
    }

    /** 목업 대신 실제 HTTP 클라이언트로 가짜 AI 서버를 부른다. 서버는 받은 metadata의 ID를 그대로 돌려준다. */
    private void aiServerResponds(int status, String body) {
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        server.createContext("/api/v1/analyze", exchange -> {
            String received = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String jobIdValue = jsonValue(received, "analysis_job_id");
            String attemptIdValue = jsonValue(received, "attempt_id");
            byte[] bytes = body
                    .replace("\"analysis_job_id\": \"0\"", "\"analysis_job_id\": \"" + jobIdValue + "\"")
                    .replace("\"attempt_id\": \"0\"", "\"attempt_id\": \"" + attemptIdValue + "\"")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        stopServer = () -> server.stop(0);
        HttpAiAnalysisClient httpClient = new HttpAiAnalysisClient(
                new AiClientProperties("http", URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                        Duration.ofSeconds(1)),
                jsonMapper);
        when(aiAnalysisClient.analyze(any(), any())).thenAnswer(
                invocation -> httpClient.analyze(invocation.getArgument(0), invocation.getArgument(1)));
    }

    private static String jsonValue(String multipartBody, String key) {
        Matcher matcher = Pattern.compile("\"" + key + "\":\"([^\"]*)\"").matcher(multipartBody);
        return matcher.find() ? matcher.group(1) : "";
    }

    private void aiReturns(Function<AiAnalysisRequest, AiAnalysisResponse> answer) {
        when(aiAnalysisClient.analyze(any(), any())).thenAnswer(
                invocation -> answer.apply(invocation.getArgument(0)));
    }

    private AiAnalysisResponse success(AiAnalysisRequest request) {
        AiAnalysisResponse template = template();
        return new AiAnalysisResponse(template.resultSchemaVersion(), template.status(), template.documentTitle(),
                contextOf(request), template.analysisResult(), null, template.executionMetadata());
    }

    private AiAnalysisResponse template() {
        AiAnalysisResponse template;
        try (var json = new ClassPathResource("mock/ai-analysis-success.json").getInputStream()) {
            template = jsonMapper.readValue(json, AiAnalysisResponse.class);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return template;
    }

    private RequestContext contextOf(AiAnalysisRequest request) {
        return new RequestContext(request.analysisJobId(), request.attemptId());
    }

    private void expireJob() {
        sync();
        jdbcTemplate.update(
                "UPDATE analysis_jobs SET deadline_at = CURRENT_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE id = ?", jobId);
    }

    /** JPA 변경을 DB에 보내고, 다음 조회가 DB 값을 읽게 한다. */
    private void sync() {
        entityManager.flush();
        entityManager.clear();
    }

    private Map<String, Object> job() {
        return jdbcTemplate.queryForMap("SELECT * FROM analysis_jobs WHERE id = ?", jobId);
    }

    private Map<String, Object> attempt() {
        return jdbcTemplate.queryForMap("SELECT * FROM analysis_attempts WHERE job_id = ?", jobId);
    }

    private String json(String column, String path, String fieldType) {
        return jdbcTemplate.queryForObject(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(" + column + ", ?)) FROM analysis_items"
                        + " WHERE job_id = ? AND field_type = ?",
                String.class, path, jobId, fieldType);
    }

    private int newStats(String status) {
        assertThat(count("analysis_stats", "1 = 1")).isEqualTo(statsBefore + 1);
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM analysis_stats s JOIN analysis_jobs j"
                        + " ON j.created_at = s.created_at AND j.completed_at = s.completed_at"
                        + " WHERE j.id = ? AND s.status = ? AND s.file_type = 'PDF'",
                Integer.class, jobId, status);
    }

    private int count(String table, String condition) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + condition, Integer.class);
    }
}
