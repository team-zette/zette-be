package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 같은 항목을 동시에 수정하는 경우. 스레드마다 트랜잭션을 커밋해야 해서 롤백하지 않고, 만든 데이터는 직접 지운다.
 */
@ActiveProfiles("local")
@SpringBootTest
class AnalysisResultConcurrencyTest {

    @Autowired
    private AnalysisResultService service;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    private long userId;
    private long itemId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        userId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, 'notice.pdf', 'PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6),
                        CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE, CURRENT_TIMESTAMP(6))
                """,
                userId);
        long jobId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, review_note,
                    excluded, confirmation_status, created_at, updated_at
                ) VALUES (?, 'FINAL_DEADLINE', 'DL-001', 1, 'PRESENT', '2026년 11월 10일까지', NULL, NULL,
                    JSON_OBJECT('locatorType', 'pdf_text'), FALSE, JSON_ARRAY(), NULL, FALSE, 'DRAFT',
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId);
        itemId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    @AfterEach
    void tearDown() {
        // 작업과 항목은 ON DELETE CASCADE로 함께 지워진다.
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void concurrentUpdatesDoNotOverwriteEachOther() throws Exception {
        CountDownLatch editLoaded = new CountDownLatch(1);
        CountDownLatch commitEdit = new CountDownLatch(1);

        // 요청 A: 수정값을 저장하고, 커밋하기 전에 멈춘다.
        CompletableFuture<Void> edit = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(
                status -> {
                    service.updateItem(userId, itemId, request("""
                            {"editedValue": {"text": "2026년 11월 12일까지"}}"""));
                    editLoaded.countDown();
                    await(commitEdit);
                }));
        assertThat(editLoaded.await(10, TimeUnit.SECONDS)).isTrue();

        // 요청 B: A가 끝나기 전에 제외를 요청한다. A가 커밋할 때까지 기다려야 한다.
        CompletableFuture<Void> exclude = CompletableFuture.runAsync(
                () -> service.updateItem(userId, itemId, request("{\"excluded\": true}")));
        assertThatStillWaiting(exclude);

        commitEdit.countDown();
        edit.get(10, TimeUnit.SECONDS);
        exclude.get(10, TimeUnit.SECONDS);

        Map<String, Object> item = jdbcTemplate.queryForMap(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(edited_value, '$.text')) AS text, excluded"
                        + " FROM analysis_items WHERE id = ?",
                itemId);
        assertThat(item).containsEntry("text", "2026년 11월 12일까지").containsEntry("excluded", true);
    }

    private void assertThatStillWaiting(CompletableFuture<Void> future) throws Exception {
        try {
            future.get(500, TimeUnit.MILLISECONDS);
            throw new AssertionError("앞선 수정이 끝나기 전에 다음 수정이 실행됐습니다.");
        } catch (TimeoutException expected) {
            // 잠금 때문에 기다리는 중이다.
        }
    }

    private UpdateAnalysisItemRequest request(String json) {
        return jsonMapper.readValue(json, UpdateAnalysisItemRequest.class);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("테스트 대기 시간이 지났습니다.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }
}
