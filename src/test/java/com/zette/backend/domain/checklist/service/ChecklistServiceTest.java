package com.zette.backend.domain.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.checklist.dto.request.UpdateChecklistItemRequest;
import com.zette.backend.domain.checklist.dto.response.ChecklistItemResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistListResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistResponse;
import com.zette.backend.domain.checklist.entity.ChecklistSourceType;
import com.zette.backend.domain.checklist.exception.ChecklistErrorCode;
import com.zette.backend.domain.checklist.service.ChecklistService.ChecklistCreation;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.exception.ErrorCode;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
class ChecklistServiceTest {

    @Autowired
    private ChecklistService service;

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
        jobId = insertJob(ownerId, "notice.pdf");
    }

    @Test
    void createUsesConfirmedDocumentsThenActions() {
        long action = insertItem(jobId, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("신청서 제출"), "원문 할 일");
        long secondDocument = insertItem(jobId, "REQUIRED_DOCUMENT", 2, "CONFIRMED", false, confirmed("통장 사본"), "원문");
        long firstDocument = insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false,
                confirmed("주민등록등본 또는 가족관계증명서"), "원문");
        insertItem(jobId, "REQUIRED_DOCUMENT", 3, "DRAFT", false, null, "확정 전");
        insertItem(jobId, "REQUIRED_DOCUMENT", 4, "NEEDS_RECONFIRM", false, confirmed("재확정 필요"), "재확정 필요");
        insertItem(jobId, "REQUIRED_DOCUMENT", 5, "CONFIRMED", true, confirmed("제외"), "제외");
        insertItem(jobId, "PERIOD", 1, "CONFIRMED", false, confirmed("기간"), "기간");

        ChecklistCreation creation = service.create(ownerId, jobId);

        assertThat(creation.created()).isTrue();
        ChecklistResponse checklist = creation.checklist();
        assertThat(checklist.jobId()).isEqualTo(jobId);
        assertThat(checklist.title()).isNull();
        assertThat(checklist.fileName()).isEqualTo("notice.pdf");
        assertThat(checklist.createdAt().getOffset().getId()).isEqualTo("+09:00");
        assertThat(checklist.items()).extracting(ChecklistItemResponse::sourceItemId)
                .containsExactly(firstDocument, secondDocument, action);
        assertThat(checklist.items()).extracting(ChecklistItemResponse::name)
                .containsExactly("주민등록등본 또는 가족관계증명서", "통장 사본", "신청서 제출");
        assertThat(checklist.items()).extracting(ChecklistItemResponse::sourceType).containsExactly(
                ChecklistSourceType.REQUIRED_DOCUMENT, ChecklistSourceType.REQUIRED_DOCUMENT,
                ChecklistSourceType.REQUIRED_ACTION);
        assertThat(checklist.items()).noneMatch(ChecklistItemResponse::completed);
        assertThat(jdbcTemplate.queryForList(
                "SELECT sort_order FROM checklist_items WHERE checklist_id = ? ORDER BY sort_order", Integer.class,
                checklist.checklistId())).containsExactly(1, 2, 3);
    }

    @Test
    void secondCreateReturnsExistingChecklist() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        ChecklistResponse first = service.create(ownerId, jobId).checklist();
        insertItem(jobId, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("나중에 확정"), "원문");

        ChecklistCreation second = service.create(ownerId, jobId);

        assertThat(second.created()).isFalse();
        assertThat(second.checklist().checklistId()).isEqualTo(first.checklistId());
        assertThat(second.checklist().items()).hasSize(1);
    }

    @Test
    void nameFallsBackToSourceValueAndIsCut() {
        long noText = insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false,
                "{\"text\": null, \"normalizedValue\": null}", "  원문 서류  ");
        long longName = insertItem(jobId, "REQUIRED_DOCUMENT", 2, "CONFIRMED", false,
                confirmed("가".repeat(300)), "원문");
        insertItem(jobId, "REQUIRED_DOCUMENT", 3, "CONFIRMED", false, confirmed(" "), null);

        ChecklistResponse checklist = service.create(ownerId, jobId).checklist();

        assertThat(checklist.items()).extracting(ChecklistItemResponse::sourceItemId).containsExactly(noText, longName);
        assertThat(checklist.items().get(0).name()).isEqualTo("원문 서류");
        assertThat(checklist.items().get(1).name()).isEqualTo("가".repeat(255));
    }

    @Test
    void jobWithoutConfirmedItemsReturns409() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "DRAFT", false, null, "등본");

        assertError(() -> service.create(ownerId, jobId), ChecklistErrorCode.NO_CONFIRMED_ITEMS);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM checklists WHERE job_id = ?", Long.class, jobId)).isZero();
    }

    @Test
    void otherUsersJobIsNotFound() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");

        assertError(() -> service.create(otherUserId, jobId), CommonErrorCode.NOT_FOUND);
        assertError(() -> service.create(ownerId, Long.MAX_VALUE), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void detailHidesDeletedItemsAndChecksOwner() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        insertItem(jobId, "REQUIRED_DOCUMENT", 2, "CONFIRMED", false, confirmed("통장"), "원문");
        ChecklistResponse created = service.create(ownerId, jobId).checklist();
        jdbcTemplate.update("UPDATE checklist_items SET deleted_at = CURRENT_TIMESTAMP(6) WHERE id = ?",
                created.items().getFirst().itemId());

        ChecklistResponse detail = service.getChecklist(ownerId, created.checklistId());

        assertThat(detail.items()).extracting(ChecklistItemResponse::name).containsExactly("통장");
        assertError(() -> service.getChecklist(otherUserId, created.checklistId()), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void listCountsItemsNewestFirst() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        insertItem(jobId, "REQUIRED_DOCUMENT", 2, "CONFIRMED", false, confirmed("통장"), "원문");
        insertItem(jobId, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("제출"), "원문");
        ChecklistResponse older = service.create(ownerId, jobId).checklist();
        jdbcTemplate.update("UPDATE checklists SET created_at = created_at - INTERVAL 1 HOUR WHERE id = ?",
                older.checklistId());
        jdbcTemplate.update("UPDATE checklist_items SET completed = TRUE WHERE id = ?", older.items().get(0).itemId());
        jdbcTemplate.update("UPDATE checklist_items SET completed = TRUE, deleted_at = CURRENT_TIMESTAMP(6) WHERE id = ?",
                older.items().get(1).itemId());
        long newerJob = insertJob(ownerId, "second.pdf");
        insertItem(newerJob, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("방문"), "원문");
        ChecklistResponse newer = service.create(ownerId, newerJob).checklist();
        long otherJob = insertJob(otherUserId, "other.pdf");
        insertItem(otherJob, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("남의 것"), "원문");
        service.create(otherUserId, otherJob);

        ChecklistListResponse list = service.getChecklists(ownerId, 0, 20);

        assertThat(list.totalElements()).isEqualTo(2);
        assertThat(list.items()).extracting(ChecklistListResponse.Item::checklistId)
                .containsExactly(newer.checklistId(), older.checklistId());
        ChecklistListResponse.Item olderItem = list.items().get(1);
        assertThat(olderItem.title()).isNull();
        assertThat(olderItem.fileName()).isEqualTo("notice.pdf");
        assertThat(olderItem.totalCount()).isEqualTo(2);
        assertThat(olderItem.completedCount()).isEqualTo(1);

        ChecklistListResponse secondPage = service.getChecklists(ownerId, 1, 1);
        assertThat(secondPage.items()).extracting(ChecklistListResponse.Item::checklistId)
                .containsExactly(older.checklistId());
    }

    @Test
    void detailShowsExtractedDeadlineAndLatestConfirmedAt() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        long latest = insertItem(jobId, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("제출"), "원문");
        insertDeadlineItem(jobId, false, "{\"dateType\": \"exact_date\", \"startIso\": \"2099-11-10\"}");
        insertDeadlineItem(jobId, true, "{\"dateType\": \"exact_date\", \"startIso\": \"2099-10-01\"}");
        jdbcTemplate.update("UPDATE analysis_items SET confirmed_at = '2026-11-02 10:00:00' WHERE job_id = ?", jobId);
        jdbcTemplate.update("UPDATE analysis_items SET confirmed_at = '2026-11-03 09:30:00' WHERE id = ?", latest);

        ChecklistResponse checklist = service.create(ownerId, jobId).checklist();

        assertThat(checklist.deadline()).isEqualTo("2099-11-10");
        assertThat(checklist.deadlineHasTime()).isFalse();
        assertThat(checklist.deadlineConfirmed()).isFalse();
        assertThat(checklist.confirmedAt()).hasToString("2026-11-03T09:30+09:00");
        assertThat(service.getChecklist(ownerId, checklist.checklistId()).confirmedAt())
                .isEqualTo(checklist.confirmedAt());
    }

    @Test
    void scheduleDeadlineTakesPrecedence() {
        long sourceItem = insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        insertDeadlineItem(jobId, false, "{\"dateType\": \"exact_date\", \"startIso\": \"2099-11-10\"}");
        jdbcTemplate.update(
                """
                INSERT INTO schedules (
                    user_id, job_id, source_item_id, type, name, deadline_at, all_day, created_at, updated_at
                ) VALUES (?, ?, ?, 'DEADLINE', '마감', '2037-10-09 18:00:00', FALSE,
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                ownerId, jobId, sourceItem);

        ChecklistResponse checklist = service.create(ownerId, jobId).checklist();

        assertThat(checklist.deadline()).isEqualTo("2037-10-09T18:00:00+09:00");
        assertThat(checklist.deadlineHasTime()).isTrue();
        assertThat(checklist.deadlineConfirmed()).isTrue();
        ChecklistListResponse.Item listed = service.getChecklists(ownerId, 0, 20).items().getFirst();
        assertThat(listed.deadline()).isEqualTo("2037-10-09T18:00:00+09:00");
        assertThat(listed.deadlineConfirmed()).isTrue();
    }

    @Test
    void checklistWithoutDeadlineHasNullDeadlineFields() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        ChecklistResponse checklist = service.create(ownerId, jobId).checklist();
        long otherJob = insertJob(ownerId, "second.pdf");
        insertItem(otherJob, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("통장"), "원문");
        insertDeadlineItem(otherJob, false, "{\"dateType\": \"exact_date\", \"startIso\": \"2099-11-10\"}");
        service.create(ownerId, otherJob);

        assertThat(checklist.deadline()).isNull();
        assertThat(checklist.deadlineHasTime()).isNull();
        assertThat(checklist.deadlineConfirmed()).isNull();
        assertThat(service.getChecklists(ownerId, 0, 20).items())
                .extracting(ChecklistListResponse.Item::jobId, ChecklistListResponse.Item::deadline)
                .containsExactlyInAnyOrder(
                        tuple(jobId, null),
                        tuple(otherJob, "2099-11-10"));
    }

    /** 다른 문서에 dateType 없는 마감 값({@code normalizedValue: {}})이 있어도 체크리스트 생성·상세·목록이 된다. */
    @Test
    void incompleteDeadlineOfAnotherJobDoesNotBreakChecklist() {
        long otherJob = insertJob(ownerId, "broken.pdf");
        long broken = insertItem(otherJob, "FINAL_DEADLINE", 1, "DRAFT", false, null, "마감 미정");
        jdbcTemplate.update(
                """
                UPDATE analysis_items SET normalized_value = JSON_OBJECT(),
                    edited_value = JSON_OBJECT('text', '마감 미정', 'normalizedValue', JSON_OBJECT())
                WHERE id = ?
                """,
                broken);
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        insertDeadlineItem(jobId, false, "{\"dateType\": \"exact_date\", \"startIso\": \"2099-11-10\"}");

        ChecklistResponse created = service.create(ownerId, jobId).checklist();

        assertThat(created.deadline()).isEqualTo("2099-11-10");
        assertThat(service.getChecklist(ownerId, created.checklistId()).deadline()).isEqualTo("2099-11-10");
        assertThat(service.getChecklists(ownerId, 0, 20).items()).extracting(ChecklistListResponse.Item::deadline)
                .containsExactly("2099-11-10");
    }

    /** 제목은 분석 작업의 공고 제목을 따른다. 체크리스트를 만든 뒤에 바뀌어도 응답에 반영된다. */
    @Test
    void titleComesFromAnalysisJob() {
        jdbcTemplate.update("UPDATE analysis_jobs SET title = '청년 월세 공고' WHERE id = ?", jobId);
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");

        ChecklistResponse created = service.create(ownerId, jobId).checklist();

        assertThat(created.title()).isEqualTo("청년 월세 공고");
        assertThat(created.fileName()).isEqualTo("notice.pdf");
        jdbcTemplate.update("UPDATE analysis_jobs SET title = '바뀐 제목' WHERE id = ?", jobId);
        entityManager.clear();
        assertThat(service.getChecklist(ownerId, created.checklistId()).title()).isEqualTo("바뀐 제목");
        assertThat(service.getChecklists(ownerId, 0, 20).items())
                .extracting(ChecklistListResponse.Item::title, ChecklistListResponse.Item::fileName)
                .containsExactly(tuple("바뀐 제목", "notice.pdf"));
    }

    @Test
    void checklistWithAllItemsDeletedHasZeroCounts() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        ChecklistResponse created = service.create(ownerId, jobId).checklist();
        jdbcTemplate.update("UPDATE checklist_items SET deleted_at = CURRENT_TIMESTAMP(6) WHERE checklist_id = ?",
                created.checklistId());

        ChecklistListResponse.Item item = service.getChecklists(ownerId, 0, 20).items().getFirst();

        assertThat(item.totalCount()).isZero();
        assertThat(item.completedCount()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "2147483647,100"})
    void invalidPageIsRejected(int page, int size) {
        assertError(() -> service.getChecklists(ownerId, page, size), CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void updateChangesOnlySentValues() {
        long itemId = createdItemId();

        ChecklistItemResponse renamed = service.updateItem(ownerId, itemId, request("{\"name\": \"  등본 1부  \"}"));
        assertThat(renamed.name()).isEqualTo("등본 1부");
        assertThat(renamed.completed()).isFalse();
        assertThat(renamed.sourceType()).isEqualTo(ChecklistSourceType.REQUIRED_DOCUMENT);

        ChecklistItemResponse completed = service.updateItem(ownerId, itemId, request("{\"completed\": true}"));
        assertThat(completed.name()).isEqualTo("등본 1부");
        assertThat(completed.completed()).isTrue();

        ChecklistItemResponse both = service.updateItem(ownerId, itemId,
                request("{\"name\": \"등본\", \"completed\": false}"));
        assertThat(both.name()).isEqualTo("등본");
        assertThat(both.completed()).isFalse();
    }

    @Test
    void sameValueDoesNotChangeUpdatedAt() {
        long itemId = createdItemId();
        jdbcTemplate.update("UPDATE checklist_items SET updated_at = '2026-01-01 00:00:00' WHERE id = ?", itemId);
        entityManager.clear();

        service.updateItem(ownerId, itemId, request("{\"name\": \"등본\", \"completed\": false}"));
        entityManager.flush();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT updated_at FROM checklist_items WHERE id = ?", String.class, itemId))
                .startsWith("2026-01-01 00:00:00");
    }

    @Test
    void nameMayBe255Characters() {
        long itemId = createdItemId();

        assertThat(service.updateItem(ownerId, itemId, request("{\"name\": \"" + "가".repeat(255) + "\"}")).name())
                .hasSize(255);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"name\": null}", "{\"name\": \"  \"}", "{\"name\": 1}", "{\"completed\": null}",
            "{\"completed\": \"true\"}", "{\"completed\": 1}", "{\"name\": \"등본\", \"completed\": \"yes\"}"})
    void invalidUpdateIsRejected(String json) {
        long itemId = createdItemId();

        assertError(() -> service.updateItem(ownerId, itemId, request(json)), CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void tooLongNameIsRejected() {
        long itemId = createdItemId();

        assertError(() -> service.updateItem(ownerId, itemId, request("{\"name\": \"" + "가".repeat(256) + "\"}")),
                CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void otherUsersItemIsNotFound() {
        long itemId = createdItemId();

        assertError(() -> service.updateItem(otherUserId, itemId, request("{\"completed\": true}")),
                CommonErrorCode.NOT_FOUND);
        assertError(() -> service.deleteItem(otherUserId, itemId), CommonErrorCode.NOT_FOUND);
        assertError(() -> service.updateItem(ownerId, Long.MAX_VALUE, request("{\"completed\": true}")),
                CommonErrorCode.NOT_FOUND);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted_at IS NULL FROM checklist_items WHERE id = ?", Boolean.class, itemId)).isTrue();
    }

    @Test
    void deleteHidesItemAndCannotBeRepeated() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        insertItem(jobId, "REQUIRED_ACTION", 1, "CONFIRMED", false, confirmed("제출"), "원문");
        ChecklistResponse checklist = service.create(ownerId, jobId).checklist();
        long deleted = checklist.items().getFirst().itemId();

        service.deleteItem(ownerId, deleted);
        entityManager.flush();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM checklist_items WHERE id = ?", Boolean.class, deleted)).isTrue();
        assertThat(service.getChecklist(ownerId, checklist.checklistId()).items())
                .extracting(ChecklistItemResponse::name).containsExactly("제출");
        assertThat(service.getChecklists(ownerId, 0, 20).items().getFirst().totalCount()).isEqualTo(1);
        assertError(() -> service.deleteItem(ownerId, deleted), CommonErrorCode.NOT_FOUND);
        assertError(() -> service.updateItem(ownerId, deleted, request("{\"completed\": true}")),
                CommonErrorCode.NOT_FOUND);
        assertThat(service.create(ownerId, jobId).checklist().items()).hasSize(1);
    }

    private long createdItemId() {
        insertItem(jobId, "REQUIRED_DOCUMENT", 1, "CONFIRMED", false, confirmed("등본"), "원문");
        return service.create(ownerId, jobId).checklist().items().getFirst().itemId();
    }

    private UpdateChecklistItemRequest request(String json) {
        return jsonMapper.readValue(json, UpdateChecklistItemRequest.class);
    }

    private void assertError(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class, exception ->
                assertThat(exception.errorCode()).isEqualTo(errorCode));
    }

    private String confirmed(String text) {
        return "{\"text\": \"" + text + "\", \"normalizedValue\": null}";
    }

    private long insertUser() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertJob(long userId, String fileName) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, ?, 'PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE,
                        CURRENT_TIMESTAMP(6))
                """,
                userId, fileName);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 확정하지 않은 최종 마감 항목 */
    private void insertDeadlineItem(long jobId, boolean excluded, String normalizedValue) {
        long itemId = insertItem(jobId, "FINAL_DEADLINE", 1, "DRAFT", excluded, null, "마감");
        jdbcTemplate.update("UPDATE analysis_items SET normalized_value = CAST(? AS JSON) WHERE id = ?",
                normalizedValue, itemId);
    }

    private long insertItem(long jobId, String fieldType, int sortOrder, String confirmationStatus, boolean excluded,
            String confirmedValue, String sourceValue) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, review_note,
                    excluded, confirmation_status, confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES (?, ?, 'AI-1', ?, 'PRESENT', ?, NULL, '근거', JSON_OBJECT('locatorType', 'pdf_text'),
                    FALSE, JSON_ARRAY(), NULL, ?, ?, CAST(? AS JSON),
                    IF(? = 'CONFIRMED', CURRENT_TIMESTAMP(6), NULL), CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId, fieldType, sortOrder, sourceValue, excluded, confirmationStatus, confirmedValue,
                confirmationStatus);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
