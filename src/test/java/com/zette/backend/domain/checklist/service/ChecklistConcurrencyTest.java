package com.zette.backend.domain.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.checklist.service.ChecklistService.ChecklistCreation;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 같은 작업으로 체크리스트를 동시에 만드는 경우. 스레드마다 트랜잭션을 커밋해야 해서 롤백하지 않고, 만든 데이터는 직접 지운다.
 */
@ActiveProfiles("local")
@SpringBootTest
class ChecklistConcurrencyTest {

    @Autowired
    private ChecklistService service;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long userId;
    private long jobId;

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
                    excluded, confirmation_status, confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES (?, 'REQUIRED_DOCUMENT', 'DOC-001', 1, 'PRESENT', '주민등록등본', NULL, NULL,
                    JSON_OBJECT('locatorType', 'pdf_text'), FALSE, JSON_ARRAY(), NULL, FALSE, 'CONFIRMED',
                    JSON_OBJECT('text', '주민등록등본', 'normalizedValue', NULL), CURRENT_TIMESTAMP(6),
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId);
    }

    @AfterEach
    void tearDown() {
        // 작업, 항목, 체크리스트는 ON DELETE CASCADE로 함께 지워진다.
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void concurrentCreatesMakeOneChecklist() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<ChecklistCreation>> requests = List.of(create(start), create(start), create(start));

        start.countDown();
        List<ChecklistCreation> results = requests.stream().map(CompletableFuture::join).toList();

        assertThat(results).filteredOn(ChecklistCreation::created).hasSize(1);
        assertThat(results).extracting(result -> result.checklist().checklistId()).containsOnly(
                results.getFirst().checklist().checklistId());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM checklists WHERE job_id = ?", Long.class, jobId)).isEqualTo(1);
    }

    private CompletableFuture<ChecklistCreation> create(CountDownLatch start) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("테스트 대기 시간이 지났습니다.");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(exception);
            }
            return service.create(userId, jobId);
        }).orTimeout(20, TimeUnit.SECONDS);
    }
}
