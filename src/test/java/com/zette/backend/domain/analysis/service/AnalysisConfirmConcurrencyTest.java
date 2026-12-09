package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import com.zette.backend.domain.checklist.dto.response.ChecklistItemResponse;
import com.zette.backend.domain.checklist.service.ChecklistService;
import com.zette.backend.domain.checklist.service.ChecklistService.ChecklistCreation;
import java.util.List;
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
 * 확정이 수정·체크리스트 생성과 겹치는 경우. 스레드마다 트랜잭션을 커밋해야 해서 롤백하지 않고, 만든 데이터는 직접 지운다.
 */
@ActiveProfiles("local")
@SpringBootTest
class AnalysisConfirmConcurrencyTest {

    @Autowired
    private AnalysisConfirmService confirmService;

    @Autowired
    private AnalysisResultService resultService;

    @Autowired
    private ChecklistService checklistService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    private long userId;
    private long jobId;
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
        jobId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, review_note,
                    excluded, confirmation_status, created_at, updated_at
                ) VALUES (?, 'REQUIRED_DOCUMENT', 'DOC-001', 1, 'PRESENT', '주민등록등본', NULL, NULL,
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
    void confirmWaitsForEditAndSavesEditedValue() throws Exception {
        CountDownLatch edited = new CountDownLatch(1);
        CountDownLatch commitEdit = new CountDownLatch(1);

        // 요청 A: 수정값을 저장하고, 커밋하기 전에 멈춘다.
        CompletableFuture<Void> edit = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(
                status -> {
                    resultService.updateItem(userId, itemId, jsonMapper.readValue(
                            "{\"editedValue\": {\"text\": \"주민등록등본 1부\"}}", UpdateAnalysisItemRequest.class));
                    edited.countDown();
                    await(commitEdit);
                }));
        assertThat(edited.await(10, TimeUnit.SECONDS)).isTrue();

        // 요청 B: A가 끝나기 전에 확정한다. A가 커밋할 때까지 기다린 뒤 수정값으로 확정해야 한다.
        CompletableFuture<Void> confirm = CompletableFuture.runAsync(
                () -> confirmService.confirm(userId, jobId, List.of(itemId)));
        try {
            confirm.get(500, TimeUnit.MILLISECONDS);
            throw new AssertionError("수정이 끝나기 전에 확정이 실행됐습니다.");
        } catch (TimeoutException expected) {
            // 잠금 때문에 기다리는 중이다.
        }

        commitEdit.countDown();
        edit.get(10, TimeUnit.SECONDS);
        confirm.get(10, TimeUnit.SECONDS);

        Map<String, Object> item = jdbcTemplate.queryForMap(
                "SELECT confirmation_status, JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.text')) AS text"
                        + " FROM analysis_items WHERE id = ?",
                itemId);
        assertThat(item).containsEntry("confirmation_status", "CONFIRMED").containsEntry("text", "주민등록등본 1부");
    }

    @Test
    void checklistCreationWaitsForConfirm() throws Exception {
        CountDownLatch confirmed = new CountDownLatch(1);
        CountDownLatch commitConfirm = new CountDownLatch(1);

        // 요청 A: 항목을 확정하고, 커밋하기 전에 멈춘다.
        CompletableFuture<Void> confirm = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(
                status -> {
                    confirmService.confirm(userId, jobId, List.of(itemId));
                    confirmed.countDown();
                    await(commitConfirm);
                }));
        assertThat(confirmed.await(10, TimeUnit.SECONDS)).isTrue();

        // 요청 B: A가 끝나기 전에 체크리스트를 만든다. A가 커밋할 때까지 기다린 뒤 확정한 항목으로 만들어야 한다.
        CompletableFuture<ChecklistCreation> create =
                CompletableFuture.supplyAsync(() -> checklistService.create(userId, jobId));
        try {
            create.get(500, TimeUnit.MILLISECONDS);
            throw new AssertionError("확정이 끝나기 전에 체크리스트 생성이 실행됐습니다.");
        } catch (TimeoutException expected) {
            // 작업 행 잠금 때문에 기다리는 중이다.
        }

        commitConfirm.countDown();
        confirm.get(10, TimeUnit.SECONDS);

        assertThat(create.get(10, TimeUnit.SECONDS).checklist().items())
                .extracting(ChecklistItemResponse::sourceItemId).containsExactly(itemId);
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
