package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.dto.response.ConfirmAnalysisItemsResponse;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.checklist.dto.response.ChecklistItemResponse;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest
@Transactional
class AnalysisConfirmServiceTest {

    private static final String AI_DATE = """
            {"dateType": "exact_date", "startIso": "2026-11-10", "endIso": "2026-11-10"}""";

    @Autowired
    private AnalysisConfirmService service;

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

    private long ownerId;
    private long otherUserId;
    private long jobId;

    @BeforeEach
    void setUp() {
        ownerId = insertUser();
        otherUserId = insertUser();
        jobId = insertJob(ownerId, "SUCCEEDED");
    }

    @Test
    void aiValueIsSavedAsConfirmedValue() {
        long itemId = insertItem(jobId, "FINAL_DEADLINE", "PRESENT", "2026년 11월 10일까지", AI_DATE, null, false, "DRAFT");

        ConfirmAnalysisItemsResponse response = service.confirm(ownerId, jobId, List.of(itemId));

        assertThat(response.confirmedItemIds()).containsExactly(itemId);
        assertThat(response.pendingChangeCount()).isZero();
        Map<String, Object> row = row(itemId);
        assertThat(row).containsEntry("confirmation_status", "CONFIRMED");
        assertThat(row.get("confirmed_at")).isNotNull();
        assertThat(json(row.get("confirmed_value"))).isEqualTo(json(
                "{\"text\": \"2026년 11월 10일까지\", \"normalizedValue\": " + AI_DATE + "}"));
    }

    @Test
    void editedValueTakesPrecedence() {
        String edited = "{\"text\": \"11월 12일까지\", \"normalizedValue\": "
                + "{\"dateType\": \"exact_date\", \"startIso\": \"2026-11-12\", \"endIso\": \"2026-11-12\"}}";
        long itemId = insertItem(jobId, "FINAL_DEADLINE", "PRESENT", "2026년 11월 10일까지", AI_DATE, edited, false,
                "NEEDS_RECONFIRM");

        service.confirm(ownerId, jobId, List.of(itemId));

        Map<String, Object> row = row(itemId);
        assertThat(row).containsEntry("confirmation_status", "CONFIRMED");
        assertThat(json(row.get("confirmed_value"))).isEqualTo(json(edited));
    }

    @Test
    void itemWithoutNormalizedValueKeepsNull() {
        long itemId = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "주민등록등본", null, null, false, "DRAFT");

        service.confirm(ownerId, jobId, List.of(itemId));

        assertThat(json(row(itemId).get("confirmed_value")))
                .isEqualTo(json("{\"text\": \"주민등록등본\", \"normalizedValue\": null}"));
    }

    @Test
    void alreadyConfirmedItemIsLeftAsIs() {
        long itemId = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");
        service.confirm(ownerId, jobId, List.of(itemId));
        entityManager.flush();
        jdbcTemplate.update("UPDATE analysis_items SET confirmed_at = '2026-01-01 00:00:00' WHERE id = ?", itemId);
        entityManager.clear();

        ConfirmAnalysisItemsResponse response = service.confirm(ownerId, jobId, List.of(itemId, itemId));
        entityManager.flush();

        assertThat(response.confirmedItemIds()).containsExactly(itemId);
        assertThat(String.valueOf(row(itemId).get("confirmed_at"))).startsWith("2026-01-01");
    }

    @Test
    void onlySelectedItemsAreConfirmedInRequestOrder() {
        long first = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");
        long second = insertItem(jobId, "REQUIRED_ACTION", "PRESENT", "제출", null, null, false, "DRAFT");
        long untouched = insertItem(jobId, "REQUIRED_ACTION", "PRESENT", "방문", null, null, false, "DRAFT");

        ConfirmAnalysisItemsResponse response = service.confirm(ownerId, jobId, List.of(second, first));

        assertThat(response.confirmedItemIds()).containsExactly(second, first);
        assertThat(row(untouched)).containsEntry("confirmation_status", "DRAFT");
    }

    @Test
    void excludedItemIsConfirmedWithoutValue() {
        long ok = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");
        long excluded = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "통장", null, null, true, "DRAFT");
        long excludedWithoutValue = insertItem(jobId, "FINAL_DEADLINE", "NOT_FOUND", null, null, null, true, "DRAFT");

        ConfirmAnalysisItemsResponse response =
                service.confirm(ownerId, jobId, List.of(ok, excluded, excludedWithoutValue));

        assertThat(response.confirmedItemIds()).containsExactly(ok, excluded, excludedWithoutValue);
        assertThat(row(excluded)).containsEntry("confirmation_status", "CONFIRMED").containsEntry("confirmed_value", null);
        assertThat(row(excludedWithoutValue)).containsEntry("confirmation_status", "CONFIRMED");
        assertThat(checklistService.create(ownerId, jobId).checklist().items())
                .extracting(ChecklistItemResponse::name).containsExactly("등본");
    }

    @Test
    void confirmedItemExcludedLaterIsReconfirmedWithoutValue() {
        long itemId = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");
        service.confirm(ownerId, jobId, List.of(itemId));
        entityManager.flush();
        jdbcTemplate.update(
                "UPDATE analysis_items SET excluded = TRUE, confirmation_status = 'NEEDS_RECONFIRM' WHERE id = ?", itemId);
        entityManager.clear();

        service.confirm(ownerId, jobId, List.of(itemId));

        assertThat(row(itemId)).containsEntry("confirmation_status", "CONFIRMED").containsEntry("confirmed_value", null);
    }

    @Test
    void errorStopsWholeRequest() {
        long ok = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");
        long noValue = insertItem(jobId, "FINAL_DEADLINE", "NOT_FOUND", null, null, null, false, "DRAFT");

        assertError(() -> service.confirm(ownerId, jobId, List.of(ok, noValue)), AnalysisErrorCode.ITEM_HAS_NO_VALUE);
        entityManager.flush();
        assertThat(row(ok)).containsEntry("confirmation_status", "DRAFT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NOT_FOUND", "NOT_APPLICABLE"})
    void itemWithoutValueNeedsInput(String itemStatus) {
        long itemId = insertItem(jobId, "FINAL_DEADLINE", itemStatus, null, null, null, false, "DRAFT");

        assertError(() -> service.confirm(ownerId, jobId, List.of(itemId)), AnalysisErrorCode.ITEM_HAS_NO_VALUE);
    }

    @Test
    void itemWithoutValueCanBeConfirmedAfterInput() {
        String edited = "{\"text\": \"예산 소진 시까지\", \"normalizedValue\": null}";
        long itemId = insertItem(jobId, "FINAL_DEADLINE", "NOT_FOUND", null, null, edited, false, "DRAFT");

        service.confirm(ownerId, jobId, List.of(itemId));

        assertThat(json(row(itemId).get("confirmed_value"))).isEqualTo(json(edited));
    }

    @Test
    void insufficientEvidenceItemCanBeConfirmed() {
        long itemId = insertItem(jobId, "PERIOD", "INSUFFICIENT_EVIDENCE", "추후 공지", null, null, false, "DRAFT");

        service.confirm(ownerId, jobId, List.of(itemId));

        assertThat(row(itemId)).containsEntry("confirmation_status", "CONFIRMED");
    }

    @Test
    void itemOfAnotherJobIsRejected() {
        long otherJob = insertJob(ownerId, "SUCCEEDED");
        long ok = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");
        long foreign = insertItem(otherJob, "REQUIRED_DOCUMENT", "PRESENT", "통장", null, null, false, "DRAFT");

        assertError(() -> service.confirm(ownerId, jobId, List.of(ok, foreign)), CommonErrorCode.INVALID_REQUEST);
        assertError(() -> service.confirm(ownerId, jobId, List.of(Long.MAX_VALUE)), CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void otherUsersJobIsNotFound() {
        long itemId = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "등본", null, null, false, "DRAFT");

        assertError(() -> service.confirm(otherUserId, jobId, List.of(itemId)), CommonErrorCode.NOT_FOUND);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "FAILED", "TIMED_OUT"})
    void unfinishedJobIsRejected(String status) {
        long unfinished = insertJob(ownerId, status);

        assertError(() -> service.confirm(ownerId, unfinished, List.of(1L)), AnalysisErrorCode.RESULT_NOT_READY);
    }

    @Test
    void confirmedItemsAreUsedByChecklistAndSchedules() {
        long document = insertItem(jobId, "REQUIRED_DOCUMENT", "PRESENT", "주민등록등본", null, null, false, "DRAFT");
        long deadline = insertItem(jobId, "FINAL_DEADLINE", "PRESENT", "서류 제출 마감", AI_DATE, null, false, "DRAFT");

        service.confirm(ownerId, jobId, List.of(document, deadline));
        entityManager.flush();

        assertThat(checklistService.create(ownerId, jobId).checklist().items())
                .extracting(ChecklistItemResponse::name).containsExactly("주민등록등본");
        assertThat(scheduleService.createSchedules(ownerId, jobId).items()).hasSize(1);
    }

    private void assertError(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class, exception ->
                assertThat(exception.errorCode()).isEqualTo(errorCode));
    }

    private Map<String, Object> row(long itemId) {
        entityManager.flush();
        return jdbcTemplate.queryForMap(
                "SELECT confirmation_status, CAST(confirmed_value AS CHAR) AS confirmed_value, confirmed_at"
                        + " FROM analysis_items WHERE id = ?",
                itemId);
    }

    private JsonNode json(Object value) {
        return jsonMapper.readTree(String.valueOf(value));
    }

    private long insertUser() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertJob(long userId, String status) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, 'notice.pdf', 'PDF', ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE,
                        IF(? = 'PROCESSING', NULL, CURRENT_TIMESTAMP(6)))
                """,
                userId, status, status);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertItem(long jobId, String fieldType, String itemStatus, String sourceValue, String normalizedValue,
            String editedValue, boolean excluded, String confirmationStatus) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, review_note, edited_value,
                    excluded, confirmation_status, created_at, updated_at
                ) VALUES (?, ?, 'AI-1', 1, ?, ?, CAST(? AS JSON), '근거', JSON_OBJECT('locatorType', 'pdf_text'),
                    FALSE, JSON_ARRAY(), NULL, CAST(? AS JSON), ?, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId, fieldType, itemStatus, sourceValue, normalizedValue, editedValue, excluded, confirmationStatus);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
