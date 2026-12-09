package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import com.zette.backend.domain.analysis.dto.response.AnalysisItemResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisResultResponse;
import com.zette.backend.domain.analysis.entity.ConfirmationStatus;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.exception.ErrorCode;
import jakarta.persistence.EntityManager;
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
import tools.jackson.databind.json.JsonMapper;

/** 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest
@Transactional
class AnalysisResultServiceTest {

    private static final String DATE_VALUE = """
            {"text": "2026년 11월 12일까지", "normalizedValue": {"dateType": "exact_date",
             "startIso": "2026-11-12", "endIso": "2026-11-12"}}""";

    @Autowired
    private AnalysisResultService service;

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
    void resultGroupsItemsByFieldInSortOrder() {
        long second = insertItem("PERIOD", 2, "DRAFT");
        long first = insertItem("PERIOD", 1, "DRAFT");
        long deadline = insertItem("FINAL_DEADLINE", 1, "DRAFT");
        jdbcTemplate.update(
                """
                UPDATE analysis_jobs SET completed_at = '2026-11-02 10:01:00', title = '청년 월세 공고',
                    page_count = 5, table_count = NULL, paragraph_count = 70, ocr_page_count = 0
                WHERE id = ?
                """,
                jobId);

        AnalysisResultResponse result = service.getResult(ownerId, jobId);

        assertThat(result.jobId()).isEqualTo(jobId);
        assertThat(result.fileName()).isEqualTo("notice.pdf");
        assertThat(result.completedAt()).hasToString("2026-11-02T10:01+09:00");
        assertThat(result.title()).isEqualTo("청년 월세 공고");
        assertThat(result.documentStatistics()).isEqualTo(
                new AnalysisResultResponse.DocumentStatistics(5, null, 70, 0));
        assertThat(result.fields().periods()).extracting(AnalysisItemResponse::itemId).containsExactly(first, second);
        assertThat(result.fields().finalDeadlines()).extracting(AnalysisItemResponse::itemId).containsExactly(deadline);
        assertThat(result.fields().eligibilityConditions()).isEmpty();

        AnalysisItemResponse item = result.fields().periods().getFirst();
        assertThat(item.normalizedValue().get("startIso").asString()).isEqualTo("2026-11-10");
        assertThat(item.sourceLocation().get("locatorType").asString()).isEqualTo("pdf_text");
        assertThat(item.reviewReasons()).containsExactly("date_incomplete");
        assertThat(item.editedValue()).isNull();
    }

    @Test
    void otherUsersJobIsNotFound() {
        expectError(() -> service.getResult(otherUserId, jobId), CommonErrorCode.NOT_FOUND);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "FAILED", "TIMED_OUT"})
    void unfinishedJobIsNotReady(String status) {
        long unfinishedJobId = insertJob(ownerId, status);

        expectError(() -> service.getResult(ownerId, unfinishedJobId), AnalysisErrorCode.RESULT_NOT_READY);
    }

    @Test
    void editedValueIsSavedAndCanBeCancelled() {
        long itemId = insertItem("FINAL_DEADLINE", 1, "DRAFT");

        AnalysisItemResponse edited = service.updateItem(ownerId, itemId, request("{\"editedValue\": " + DATE_VALUE + "}"));

        assertThat(edited.editedValue().get("text").asString()).isEqualTo("2026년 11월 12일까지");
        assertThat(edited.excluded()).isFalse();
        assertThat(edited.confirmationStatus()).isEqualTo(ConfirmationStatus.DRAFT);
        // 일정 생성 코드가 이 경로로 읽는다.
        assertThat(stored(itemId, "$.normalizedValue.startIso")).isEqualTo("2026-11-12");

        AnalysisItemResponse cancelled = service.updateItem(ownerId, itemId, request("{\"editedValue\": null}"));

        assertThat(cancelled.editedValue()).isNull();
        assertThat(column(itemId, "edited_value")).isNull();
    }

    @Test
    void onlySentFieldsChange() {
        long itemId = insertItem("FINAL_DEADLINE", 1, "DRAFT");
        service.updateItem(ownerId, itemId, request("{\"editedValue\": " + DATE_VALUE + "}"));

        AnalysisItemResponse excluded = service.updateItem(ownerId, itemId, request("{\"excluded\": true}"));

        assertThat(excluded.excluded()).isTrue();
        assertThat(excluded.editedValue()).isNotNull();
        assertThat(column(itemId, "excluded")).isEqualTo(true);
    }

    @Test
    void editedValueWithoutNormalizedValueStoresNull() {
        long itemId = insertItem("REQUIRED_DOCUMENT", 1, "DRAFT");

        AnalysisItemResponse edited = service.updateItem(
                ownerId, itemId, request("{\"editedValue\": {\"text\": \"  주민등록등본 1부  \"}}"));

        assertThat(edited.editedValue().get("text").asString()).isEqualTo("주민등록등본 1부");
        assertThat(edited.editedValue().get("normalizedValue").isNull()).isTrue();
    }

    @Test
    void unconfirmedItemHasNoConfirmedValue() {
        long itemId = insertItem("FINAL_DEADLINE", 1, "DRAFT");

        AnalysisItemResponse edited = service.updateItem(ownerId, itemId, request("{\"excluded\": true}"));

        assertThat(edited.confirmedValue()).isNull();
    }

    @Test
    void changingConfirmedItemNeedsReconfirm() {
        long itemId = insertItem("FINAL_DEADLINE", 1, "CONFIRMED");
        Object confirmedAt = column(itemId, "confirmed_at");

        AnalysisItemResponse edited = service.updateItem(ownerId, itemId, request("{\"excluded\": true}"));

        assertThat(edited.confirmationStatus()).isEqualTo(ConfirmationStatus.NEEDS_RECONFIRM);
        assertThat(edited.confirmedAt()).isNotNull();
        // 재확정 전까지 이전 확정값을 그대로 보여 줘서 되돌릴 수 있다.
        assertThat(edited.confirmedValue().get("text").asString()).isEqualTo("2026년 11월 10일까지");
        assertThat(column(itemId, "confirmed_at")).isEqualTo(confirmedAt);
        assertThat(column(itemId, "confirmed_value")).isNotNull();
    }

    @Test
    void sameValueDoesNotRequireReconfirm() {
        long itemId = insertItem("FINAL_DEADLINE", 1, "CONFIRMED");
        jdbcTemplate.update("UPDATE analysis_items SET edited_value = ? WHERE id = ?", DATE_VALUE, itemId);

        // 키 순서가 달라도 같은 값이다.
        AnalysisItemResponse unchanged = service.updateItem(ownerId, itemId, request("""
                {"excluded": false, "editedValue": {"normalizedValue": {"endIso": "2026-11-12",
                 "startIso": "2026-11-12", "dateType": "exact_date"}, "text": "2026년 11월 12일까지"}}"""));

        assertThat(unchanged.confirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(column(itemId, "confirmation_status")).isEqualTo("CONFIRMED");
    }

    @Test
    void otherUsersItemIsNotFound() {
        long itemId = insertItem("PERIOD", 1, "DRAFT");

        expectError(() -> service.updateItem(otherUserId, itemId, request("{\"excluded\": true}")),
                CommonErrorCode.NOT_FOUND);
        assertThat(column(itemId, "excluded")).isEqualTo(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"excluded\": null}",
        "{\"excluded\": \"true\"}",
        "{\"editedValue\": \"2026-11-12\"}",
        "{\"editedValue\": {}}",
        "{\"editedValue\": {\"text\": \"  \"}}",
        "{\"editedValue\": {\"text\": 1}}",
        "{\"editedValue\": {\"text\": \"a\", \"normalizedValue\": \"2026-11-12\"}}",
        "{\"editedValue\": {\"text\": \"a\", \"memo\": \"b\"}}"
    })
    void invalidRequestIsRejectedWithoutChange(String body) {
        long itemId = insertItem("PERIOD", 1, "CONFIRMED");

        expectError(() -> service.updateItem(ownerId, itemId, request(body)), CommonErrorCode.INVALID_REQUEST);
        assertThat(column(itemId, "confirmation_status")).isEqualTo("CONFIRMED");
    }

    private UpdateAnalysisItemRequest request(String json) {
        return jsonMapper.readValue(json, UpdateAnalysisItemRequest.class);
    }

    private void expectError(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(errorCode));
    }

    private Object column(long itemId, String column) {
        entityManager.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM analysis_items WHERE id = ?", itemId);
        return row.get(column);
    }

    private String stored(long itemId, String path) {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(edited_value, ?)) FROM analysis_items WHERE id = ?",
                String.class, path, itemId);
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

    private long insertItem(String fieldType, int sortOrder, String confirmationStatus) {
        boolean confirmed = "CONFIRMED".equals(confirmationStatus);
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, review_note,
                    excluded, confirmation_status, confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, 'PRESENT', '2026년 11월 10일까지',
                    JSON_OBJECT('dateType', 'exact_date', 'startIso', '2026-11-10', 'endIso', '2026-11-10'),
                    '신청은 2026년 11월 10일까지 가능합니다.', JSON_OBJECT('locatorType', 'pdf_text', 'page', 1),
                    TRUE, JSON_ARRAY('date_incomplete'), '마감 시각이 문서에 없습니다.', FALSE, ?,
                    IF(?, JSON_OBJECT('text', '2026년 11월 10일까지'), NULL), IF(?, CURRENT_TIMESTAMP(6), NULL),
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId, fieldType, fieldType + "-" + sortOrder, sortOrder, confirmationStatus, confirmed, confirmed);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
