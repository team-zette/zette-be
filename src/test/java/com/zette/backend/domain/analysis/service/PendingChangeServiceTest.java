package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.dto.request.ResolvePendingChangesRequest;
import com.zette.backend.domain.analysis.dto.response.PendingChangeListResponse;
import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import com.zette.backend.domain.analysis.entity.PendingChangeType;
import com.zette.backend.domain.checklist.service.ChecklistService;
import com.zette.backend.domain.schedule.service.ScheduleService;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.exception.ErrorCode;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 반영 대기 변경 조회와 반영·무시. 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest
@Transactional
class PendingChangeServiceTest {

    @Autowired
    private PendingChangeService service;

    @Autowired
    private AnalysisConfirmService confirmService;

    @Autowired
    private ChecklistService checklistService;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private long userId;
    private long otherUserId;
    private long jobId;
    private long documentId;
    private long deadlineId;

    /** 서류 1개(체크리스트)와 마감 1개(일정)를 만든 뒤 둘 다 고쳐 다시 확정해, 변경 2개가 있는 상태. */
    @BeforeEach
    void setUp() {
        userId = insertUser();
        otherUserId = insertUser();
        jobId = insertJob(userId);
        documentId = insertItem("REQUIRED_DOCUMENT", "등본", null);
        deadlineId = insertItem("FINAL_DEADLINE", "서류 제출 마감", date("2026-11-10"));
        confirmService.confirm(userId, jobId, List.of(documentId, deadlineId));
        entityManager.flush();
        checklistService.create(userId, jobId);
        scheduleService.createSchedules(userId, jobId);
        jdbcTemplate.update("UPDATE checklist_items SET completed = TRUE WHERE source_item_id = ?", documentId);
        markForReconfirm(documentId, "{\"text\": \"주민등록등본\", \"normalizedValue\": null}");
        markForReconfirm(deadlineId, "{\"text\": \"최종 마감\", \"normalizedValue\": " + date("2026-11-12") + "}");
        confirmService.confirm(userId, jobId, List.of(documentId, deadlineId));
        entityManager.flush();
    }

    @Test
    void pendingChangesAreListedInOrder() {
        List<PendingChangeListResponse.Item> items = service.getPendingChanges(userId, jobId).items();

        assertThat(items).extracting(PendingChangeListResponse.Item::sourceItemId)
                .containsExactly(documentId, deadlineId);
        PendingChangeListResponse.Item schedule = items.get(1);
        assertThat(schedule.targetType()).isEqualTo(PendingChangeTargetType.SCHEDULE);
        assertThat(schedule.changeType()).isEqualTo(PendingChangeType.UPDATE);
        assertThat(schedule.targetId()).isEqualTo(scheduleId());
        assertThat(schedule.before().path("deadline").asString()).isEqualTo("2026-11-10");
        assertThat(schedule.after().path("deadline").asString()).isEqualTo("2026-11-12");
        assertThat(schedule.after().path("name").asString()).isEqualTo("최종 마감");
    }

    @Test
    void otherUsersJobIsNotFound() {
        assertError(() -> service.getPendingChanges(otherUserId, jobId), CommonErrorCode.NOT_FOUND);
        assertError(() -> resolve(otherUserId, List.of(changeId(documentId)), List.of()), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void appliedChangesOverwriteTargetsAndKeepCompletion() {
        PendingChangeListResponse remaining =
                resolve(userId, List.of(changeId(documentId), changeId(deadlineId)), List.of());

        assertThat(remaining.items()).isEmpty();
        assertThat(jdbcTemplate.queryForMap(
                "SELECT name, completed FROM checklist_items WHERE source_item_id = ?", documentId))
                .containsEntry("name", "주민등록등본").containsEntry("completed", true);
        assertThat(scheduleService.findActiveScheduleForUpdate(scheduleId()).orElseThrow())
                .satisfies(value -> {
                    assertThat(value.name()).isEqualTo("최종 마감");
                    assertThat(value.deadline()).isEqualTo("2026-11-12");
                });
        assertThat(statuses()).containsOnly("APPLIED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pending_changes WHERE job_id = ? AND resolved_at IS NULL", Long.class, jobId))
                .isZero();
    }

    @Test
    void discardedChangeLeavesTargetAsIs() {
        PendingChangeListResponse remaining = resolve(userId, List.of(), List.of(changeId(documentId)));

        assertThat(remaining.items()).extracting(PendingChangeListResponse.Item::sourceItemId)
                .containsExactly(deadlineId);
        assertThat(checklistItemName()).isEqualTo("등본");
        assertThat(statusOf(documentId)).isEqualTo("DISCARDED");
    }

    @Test
    void deleteChangesRemoveTargets() {
        markExcludedAndReconfirm();

        resolve(userId, List.of(changeId(documentId), changeId(deadlineId)), List.of());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM checklist_items WHERE source_item_id = ?", Boolean.class,
                documentId)).isTrue();
        assertThat(scheduleService.findActiveScheduleForUpdate(scheduleId())).isEmpty();
    }

    @Test
    void alreadyResolvedIdsAreSkipped() {
        long changeId = changeId(documentId);
        resolve(userId, List.of(changeId), List.of());
        jdbcTemplate.update("UPDATE checklist_items SET name = '사용자 이름' WHERE source_item_id = ?", documentId);

        resolve(userId, List.of(), List.of(changeId));

        assertThat(statusOf(documentId)).isEqualTo("APPLIED");
        assertThat(checklistItemName()).isEqualTo("사용자 이름");
    }

    @Test
    void changeOfDeletedTargetIsDiscarded() {
        long changeId = changeId(documentId);
        jdbcTemplate.update("UPDATE checklist_items SET deleted_at = CURRENT_TIMESTAMP(6) WHERE source_item_id = ?",
                documentId);

        PendingChangeListResponse remaining = resolve(userId, List.of(changeId), List.of());

        assertThat(statusOf(documentId)).isEqualTo("DISCARDED");
        assertThat(remaining.items()).extracting(PendingChangeListResponse.Item::sourceItemId)
                .containsExactly(deadlineId);
    }

    @Test
    void invalidRequestsAreRejected() {
        long changeId = changeId(documentId);
        assertError(() -> resolve(userId, List.of(), List.of()), CommonErrorCode.INVALID_REQUEST);
        assertError(() -> resolve(userId, List.of(changeId), List.of(changeId)), CommonErrorCode.INVALID_REQUEST);
        assertError(() -> resolve(userId, List.of(Long.MAX_VALUE), List.of()), CommonErrorCode.INVALID_REQUEST);

        long otherJob = insertJob(userId);
        assertError(() -> resolve(userId, otherJob, List.of(changeId)), CommonErrorCode.INVALID_REQUEST);
        assertThat(statuses()).containsOnly("PENDING");
    }

    private void markExcludedAndReconfirm() {
        entityManager.flush();
        jdbcTemplate.update(
                "UPDATE analysis_items SET excluded = TRUE, confirmation_status = 'NEEDS_RECONFIRM' WHERE job_id = ?",
                jobId);
        entityManager.clear();
        confirmService.confirm(userId, jobId, List.of(documentId, deadlineId));
        entityManager.flush();
    }

    private PendingChangeListResponse resolve(long requester, List<Long> apply, List<Long> discard) {
        PendingChangeListResponse response =
                service.resolve(requester, jobId, new ResolvePendingChangesRequest(apply, discard));
        entityManager.flush();
        return response;
    }

    private PendingChangeListResponse resolve(long requester, long targetJobId, List<Long> apply) {
        return service.resolve(requester, targetJobId, new ResolvePendingChangesRequest(apply, List.of()));
    }

    private void assertError(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class, exception ->
                assertThat(exception.errorCode()).isEqualTo(errorCode));
    }

    private long changeId(long sourceItemId) {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT id FROM pending_changes WHERE source_item_id = ? AND status = 'PENDING'", Long.class,
                sourceItemId);
    }

    private String statusOf(long sourceItemId) {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT status FROM pending_changes WHERE source_item_id = ?", String.class, sourceItemId);
    }

    private List<String> statuses() {
        entityManager.flush();
        return jdbcTemplate.queryForList("SELECT status FROM pending_changes WHERE job_id = ?", String.class, jobId);
    }

    private String checklistItemName() {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT name FROM checklist_items WHERE source_item_id = ?", String.class, documentId);
    }

    private long scheduleId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM schedules WHERE source_item_id = ?", Long.class, deadlineId);
    }

    private void markForReconfirm(long itemId, String editedValue) {
        entityManager.flush();
        jdbcTemplate.update(
                """
                UPDATE analysis_items SET edited_value = CAST(? AS JSON), confirmation_status = 'NEEDS_RECONFIRM'
                WHERE id = ?
                """,
                editedValue, itemId);
        entityManager.clear();
    }

    private static String date(String date) {
        return "{\"dateType\": \"exact_date\", \"startIso\": \"" + date + "\", \"endIso\": \"" + date + "\"}";
    }

    private long insertUser() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        return lastId();
    }

    private long insertJob(long ownerId) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, 'notice.pdf', 'PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6),
                        CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE, CURRENT_TIMESTAMP(6))
                """,
                ownerId);
        return lastId();
    }

    private long insertItem(String fieldType, String sourceValue, String normalizedValue) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, excluded, confirmation_status,
                    created_at, updated_at
                ) VALUES (?, ?, 'AI-1', 1, 'PRESENT', ?, CAST(? AS JSON), '근거', JSON_OBJECT('locatorType', 'pdf_text'),
                    FALSE, JSON_ARRAY(), FALSE, 'DRAFT', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId, fieldType, sourceValue, normalizedValue);
        return lastId();
    }

    private long lastId() {
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
