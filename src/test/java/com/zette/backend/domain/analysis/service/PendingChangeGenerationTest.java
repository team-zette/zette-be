package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.checklist.service.ChecklistService;
import com.zette.backend.domain.schedule.service.ScheduleService;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 재확정 시 반영 대기 변경 생성. 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest
@Transactional
class PendingChangeGenerationTest {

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

    @Autowired
    private JsonMapper jsonMapper;

    private long userId;
    private long jobId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        userId = lastId();
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, 'notice.pdf', 'PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6),
                        CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE, CURRENT_TIMESTAMP(6))
                """,
                userId);
        jobId = lastId();
    }

    @Test
    void changedNameBecomesChecklistUpdate() {
        long itemId = documentWithChecklist("등본");

        int count = reconfirm(itemId, edited("주민등록등본", null));

        assertThat(count).isEqualTo(1);
        Map<String, Object> change = onlyChange();
        assertThat(change).containsEntry("target_type", "CHECKLIST_ITEM").containsEntry("change_type", "UPDATE")
                .containsEntry("status", "PENDING").containsEntry("source_item_id", itemId);
        assertThat(json(change.get("before_value")).path("name").asString()).isEqualTo("등본");
        assertThat(json(change.get("after_value")).path("name").asString()).isEqualTo("주민등록등본");
        assertThat(checklistItemName(itemId)).isEqualTo("등본");
    }

    @Test
    void excludedItemBecomesDeletes() {
        long document = documentWithChecklist("등본");
        long deadline = deadlineWithSchedule("서류 제출 마감", "2026-11-10");

        markForReconfirm(document, null, true);
        markForReconfirm(deadline, null, true);
        int count = confirmService.confirm(userId, jobId, List.of(document, deadline)).pendingChangeCount();

        assertThat(count).isEqualTo(2);
        assertThat(changes()).extracting(row -> row.get("target_type") + ":" + row.get("change_type"))
                .containsExactlyInAnyOrder("CHECKLIST_ITEM:DELETE", "SCHEDULE:DELETE");
        assertThat(changes()).allSatisfy(row -> assertThat(row.get("after_value")).isNull());
    }

    @Test
    void sameValueMakesNoChange() {
        long itemId = documentWithChecklist("등본");

        assertThat(reconfirm(itemId, edited("등본", null))).isZero();
        assertThat(changes()).isEmpty();
    }

    @Test
    void dateChangeKeepsScheduleNameEditedByUser() {
        long itemId = deadlineWithSchedule("서류 제출 마감", "2026-11-10");
        jdbcTemplate.update("UPDATE schedules SET name = '내가 고친 이름' WHERE source_item_id = ?", itemId);

        reconfirm(itemId, edited("서류 제출 마감", date("2026-11-12")));

        JsonNode after = json(onlyChange().get("after_value"));
        assertThat(after.path("name").asString()).isEqualTo("내가 고친 이름");
        assertThat(after.path("deadline").asString()).isEqualTo("2026-11-12");
        assertThat(after.path("type").asString()).isEqualTo("DEADLINE");
    }

    @Test
    void nameChangeKeepsScheduleDateEditedByUser() {
        long itemId = deadlineWithSchedule("서류 제출 마감", "2026-11-10");
        jdbcTemplate.update(
                "UPDATE schedules SET deadline_at = '2026-11-20 00:00:00' WHERE source_item_id = ?", itemId);

        reconfirm(itemId, edited("최종 제출 마감", date("2026-11-10")));

        JsonNode change = json(onlyChange().get("after_value"));
        assertThat(change.path("name").asString()).isEqualTo("최종 제출 마감");
        assertThat(change.path("deadline").asString()).isEqualTo("2026-11-20");
    }

    @Test
    void valueWithoutFixedDateDeletesSchedule() {
        long itemId = deadlineWithSchedule("서류 제출 마감", "2026-11-10");

        reconfirm(itemId, edited("추후 공지", "{\"dateType\": \"unknown\", \"startIso\": null, \"endIso\": null}"));

        assertThat(onlyChange()).containsEntry("target_type", "SCHEDULE").containsEntry("change_type", "DELETE");
    }

    /** 대상마다 최신 1개만 남고, 앞선 변경에서 바뀐 이름은 이어받는다. */
    @Test
    void laterReconfirmReplacesEarlierChangeAndKeepsItsName() {
        long itemId = deadlineWithSchedule("서류 제출 마감", "2026-11-10");
        reconfirm(itemId, edited("최종 제출 마감", date("2026-11-10")));

        reconfirm(itemId, edited("최종 제출 마감", date("2026-11-12")));

        JsonNode after = json(onlyChange().get("after_value"));
        assertThat(after.path("name").asString()).isEqualTo("최종 제출 마감");
        assertThat(after.path("deadline").asString()).isEqualTo("2026-11-12");
    }

    @Test
    void revertingToCurrentValueRemovesEarlierChange() {
        long itemId = documentWithChecklist("등본");
        reconfirm(itemId, edited("주민등록등본", null));

        assertThat(reconfirm(itemId, edited("등본", null))).isZero();
        assertThat(changes()).isEmpty();
    }

    @Test
    void firstConfirmAfterChecklistMakesNoChange() {
        documentWithChecklist("등본");
        long later = insertItem("REQUIRED_DOCUMENT", "가족관계증명서", null);

        assertThat(confirmService.confirm(userId, jobId, List.of(later)).pendingChangeCount()).isZero();
        assertThat(changes()).isEmpty();
    }

    @Test
    void changeOfDeletedTargetIsNotCounted() {
        long first = documentWithChecklist("등본");
        long second = insertItem("REQUIRED_DOCUMENT", "초본", null);
        confirmService.confirm(userId, jobId, List.of(second));
        reconfirm(first, edited("주민등록등본", null));
        jdbcTemplate.update(
                "UPDATE checklist_items SET deleted_at = CURRENT_TIMESTAMP(6) WHERE source_item_id = ?", first);

        assertThat(reconfirm(second, edited("주민등록초본", null))).isZero();
    }

    private long documentWithChecklist(String name) {
        long itemId = insertItem("REQUIRED_DOCUMENT", name, null);
        confirmService.confirm(userId, jobId, List.of(itemId));
        entityManager.flush();
        checklistService.create(userId, jobId);
        entityManager.flush();
        return itemId;
    }

    private long deadlineWithSchedule(String name, String date) {
        long itemId = insertItem("FINAL_DEADLINE", name, date(date));
        confirmService.confirm(userId, jobId, List.of(itemId));
        entityManager.flush();
        scheduleService.createSchedules(userId, jobId);
        return itemId;
    }

    /** 항목을 고치고 다시 확정한다. 확정 응답의 반영 대기 수를 돌려준다. */
    private int reconfirm(long itemId, String editedValue) {
        markForReconfirm(itemId, editedValue, false);
        int count = confirmService.confirm(userId, jobId, List.of(itemId)).pendingChangeCount();
        entityManager.flush();
        return count;
    }

    private void markForReconfirm(long itemId, String editedValue, boolean excluded) {
        entityManager.flush();
        jdbcTemplate.update(
                """
                UPDATE analysis_items
                SET edited_value = CAST(? AS JSON), excluded = ?, confirmation_status = 'NEEDS_RECONFIRM'
                WHERE id = ?
                """,
                editedValue, excluded, itemId);
        entityManager.clear();
    }

    private String edited(String text, String normalizedValue) {
        return "{\"text\": \"" + text + "\", \"normalizedValue\": " + normalizedValue + "}";
    }

    private static String date(String date) {
        return "{\"dateType\": \"exact_date\", \"startIso\": \"" + date + "\", \"endIso\": \"" + date + "\"}";
    }

    private Map<String, Object> onlyChange() {
        List<Map<String, Object>> changes = changes();
        assertThat(changes).hasSize(1);
        return changes.getFirst();
    }

    private List<Map<String, Object>> changes() {
        entityManager.flush();
        return jdbcTemplate.queryForList(
                """
                SELECT source_item_id, target_type, change_type, status,
                       CAST(before_value AS CHAR) AS before_value, CAST(after_value AS CHAR) AS after_value
                FROM pending_changes WHERE job_id = ? ORDER BY id
                """,
                jobId);
    }

    private String checklistItemName(long sourceItemId) {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT name FROM checklist_items WHERE source_item_id = ?", String.class, sourceItemId);
    }

    private JsonNode json(Object value) {
        return jsonMapper.readTree(String.valueOf(value));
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
