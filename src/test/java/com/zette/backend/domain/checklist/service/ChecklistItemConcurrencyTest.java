package com.zette.backend.domain.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.checklist.dto.request.UpdateChecklistItemRequest;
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
 * 같은 체크리스트 항목을 동시에 바꾸는 경우. 스레드마다 트랜잭션을 커밋해야 해서 롤백하지 않고, 만든 데이터는 직접 지운다.
 */
@ActiveProfiles("local")
@SpringBootTest
class ChecklistItemConcurrencyTest {

    @Autowired
    private ChecklistService service;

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
                    excluded, confirmation_status, confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES (?, 'REQUIRED_DOCUMENT', 'DOC-001', 1, 'PRESENT', '주민등록등본', NULL, NULL,
                    JSON_OBJECT('locatorType', 'pdf_text'), FALSE, JSON_ARRAY(), NULL, FALSE, 'CONFIRMED',
                    JSON_OBJECT('text', '주민등록등본', 'normalizedValue', NULL), CURRENT_TIMESTAMP(6),
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId);
        itemId = service.create(userId, jobId).checklist().items().getFirst().itemId();
    }

    @AfterEach
    void tearDown() {
        // 작업, 항목, 체크리스트는 ON DELETE CASCADE로 함께 지워진다.
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void concurrentUpdatesDoNotOverwriteEachOther() throws Exception {
        CountDownLatch renamed = new CountDownLatch(1);
        CountDownLatch commitRename = new CountDownLatch(1);

        // 요청 A: 이름을 바꾸고, 커밋하기 전에 멈춘다.
        CompletableFuture<Void> rename = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(
                status -> {
                    service.updateItem(userId, itemId, request("{\"name\": \"주민등록등본 1부\"}"));
                    renamed.countDown();
                    await(commitRename);
                }));
        assertThat(renamed.await(10, TimeUnit.SECONDS)).isTrue();

        // 요청 B: A가 끝나기 전에 완료 체크를 요청한다. A가 커밋할 때까지 기다려야 한다.
        CompletableFuture<Void> complete = CompletableFuture.runAsync(
                () -> service.updateItem(userId, itemId, request("{\"completed\": true}")));
        try {
            complete.get(500, TimeUnit.MILLISECONDS);
            throw new AssertionError("앞선 변경이 끝나기 전에 다음 변경이 실행됐습니다.");
        } catch (TimeoutException expected) {
            // 잠금 때문에 기다리는 중이다.
        }

        commitRename.countDown();
        rename.get(10, TimeUnit.SECONDS);
        complete.get(10, TimeUnit.SECONDS);

        Map<String, Object> item = jdbcTemplate.queryForMap(
                "SELECT name, completed FROM checklist_items WHERE id = ?", itemId);
        assertThat(item).containsEntry("name", "주민등록등본 1부").containsEntry("completed", true);
    }

    private UpdateChecklistItemRequest request(String json) {
        return jsonMapper.readValue(json, UpdateChecklistItemRequest.class);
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
