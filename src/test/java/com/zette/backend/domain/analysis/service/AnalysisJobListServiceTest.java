package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse.Counts;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse.Item;
import com.zette.backend.domain.analysis.dto.response.AnalysisProcessingStage;
import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest
@Transactional
class AnalysisJobListServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Autowired
    private AnalysisJobListService service;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long userId;
    private Instant now;
    private LocalDate today;
    private int jobSequence;

    @BeforeEach
    void setUp() {
        userId = insertUser();
        now = Instant.now();
        today = LocalDate.now(SEOUL);
    }

    @Test
    void itemCountsExcludeExcludedItems() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "PERIOD", false, "CONFIRMED", null, null);
        insertItem(jobId, "PERIOD", false, "DRAFT", null, null);
        insertItem(jobId, "REQUIRED_ACTION", false, "NEEDS_RECONFIRM", null, null);
        insertItem(jobId, "REQUIRED_ACTION", true, "CONFIRMED", null, null);
        insertItem(jobId, "REQUIRED_ACTION", false, "DRAFT", null, null);

        Item item = only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20));

        assertThat(item.itemCount()).isEqualTo(4);
        assertThat(item.confirmedCount()).isEqualTo(1);
        assertThat(item.unconfirmedCount()).isEqualTo(3);
        assertThat(item.excludedCount()).isEqualTo(1);
        assertThat(item.failureCode()).isNull();
    }

    @Test
    void todoCountsComeFromChecklist() {
        long withChecklist = insertJob("checklist.pdf", "SUCCEEDED");
        long checklistId = insertChecklist(withChecklist);
        insertChecklistItem(checklistId, withChecklist, true, false);
        insertChecklistItem(checklistId, withChecklist, false, false);
        insertChecklistItem(checklistId, withChecklist, false, false);
        insertChecklistItem(checklistId, withChecklist, true, true);
        long allDeleted = insertJob("deleted.pdf", "SUCCEEDED");
        insertChecklistItem(insertChecklist(allDeleted), allDeleted, true, true);
        long withoutChecklist = insertJob("none.pdf", "SUCCEEDED");
        // 분석 결과의 "해야 할 일" 항목은 세지 않는다.
        insertItem(withoutChecklist, "REQUIRED_ACTION", false, "CONFIRMED", null, null);

        AnalysisJobListResponse response = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20);

        assertThat(response.items()).extracting(Item::jobId, Item::todoCount, Item::todoDoneCount)
                .containsExactlyInAnyOrder(
                        tuple(withChecklist, 3L, 1L),
                        tuple(allDeleted, 0L, 0L),
                        tuple(withoutChecklist, 0L, 0L));
    }

    /** 분석 중인 문서만 단계가 있다. 다른 사용자의 실행 중 시도는 섞이지 않는다. */
    @Test
    void processingStageIsShownOnlyForProcessingJobs() {
        long queued = insertJob("queued.pdf", "PROCESSING");
        long analyzing = insertJob("analyzing.pdf", "PROCESSING");
        long done = insertJob("done.pdf", "SUCCEEDED");
        insertAttempt(analyzing, "RUNNING");
        insertAttempt(done, "SUCCEEDED");
        long otherUser = insertUser();
        insertAttempt(insertJob(otherUser, "other.pdf", "PROCESSING"), "RUNNING");

        assertThat(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20).items())
                .extracting(Item::jobId, Item::processingStage)
                .containsExactlyInAnyOrder(
                        tuple(queued, AnalysisProcessingStage.QUEUED),
                        tuple(analyzing, AnalysisProcessingStage.ANALYZING),
                        tuple(done, null));
    }

    @Test
    void failedJobHasFailureCodeAndNoCounts() {
        long jobId = insertJob("broken.pdf", "FAILED");
        jdbcTemplate.update("UPDATE analysis_jobs SET failure_code = 'OCR_FAILED' WHERE id = ?", jobId);

        Item item = only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20));

        assertThat(item.failureCode()).isEqualTo(AnalysisFailureCode.OCR_FAILED);
        assertThat(item.itemCount()).isZero();
        assertThat(item.scheduleCount()).isZero();
        assertThat(item.deadline()).isNull();
        assertThat(item.deadlineHasTime()).isNull();
        assertThat(item.deadlineConfirmed()).isNull();
    }

    @Test
    void scheduleDeadlineIsUsedWhenScheduleExists() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "CONFIRMED", date("exact_date", today.plusDays(5), null), null);
        Instant scheduled = today.plusDays(10).atTime(18, 0).atZone(SEOUL).toInstant();
        insertSchedule(jobId, "DEADLINE", scheduled, false, false);
        insertSchedule(jobId, "PERIOD", null, true, false);
        insertSchedule(jobId, "DEADLINE", today.plusDays(1).atStartOfDay(SEOUL).toInstant(), true, true);

        Item item = only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20));

        assertThat(item.deadline()).isEqualTo(today.plusDays(10) + "T18:00:00+09:00");
        assertThat(item.deadlineHasTime()).isTrue();
        assertThat(item.deadlineConfirmed()).isTrue();
        assertThat(item.scheduleCount()).isEqualTo(2);
    }

    @Test
    void allDayScheduleDeadlineIsDateOnly() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertSchedule(jobId, "DEADLINE", today.plusDays(3).atStartOfDay(SEOUL).toInstant(), true, false);

        Item item = only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20));

        assertThat(item.deadline()).isEqualTo(today.plusDays(3).toString());
        assertThat(item.deadlineHasTime()).isFalse();
    }

    @Test
    void extractedDeadlineIsNearestUpcomingWhenNoSchedule() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.minusDays(3), null), null);
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.plusDays(7), null), null);
        insertItem(jobId, "FINAL_DEADLINE", true, "DRAFT", date("exact_date", today.plusDays(1), null), null);

        Item item = only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20));

        assertThat(item.deadline()).isEqualTo(today.plusDays(7).toString());
        assertThat(item.deadlineHasTime()).isFalse();
        assertThat(item.deadlineConfirmed()).isFalse();
    }

    @Test
    void todayIsNotPassedForDateOnlyDeadline() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today, null), null);
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.plusDays(4), null), null);

        assertThat(only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20)).deadline())
                .isEqualTo(today.toString());
    }

    @Test
    void mostRecentPassedDeadlineIsUsedWhenAllPassed() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.minusDays(10), null), null);
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.minusDays(2), null), null);

        assertThat(only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20)).deadline())
                .isEqualTo(today.minusDays(2).toString());
    }

    @Test
    void editedValueTakesPrecedence() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        String edited = "{\"text\": \"수정\", \"normalizedValue\": "
                + date("exact_datetime", null, null).replace("\"startIso\": null",
                        "\"startIso\": \"" + today.plusDays(4) + "T18:00:00+09:00\"") + "}";
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.plusDays(20), null), edited);

        Item item = only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20));

        assertThat(item.deadline()).isEqualTo(today.plusDays(4) + "T18:00:00+09:00");
        assertThat(item.deadlineHasTime()).isTrue();
    }

    @Test
    void editedTextWithoutDateHasNoDeadline() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.plusDays(20), null),
                "{\"text\": \"예산 소진 시까지\", \"normalizedValue\": null}");

        assertThat(only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20)).deadline()).isNull();
    }

    /** 항목 수정 API가 허용하는 {@code normalizedValue: {}}처럼 dateType이 없어도 목록 전체가 실패하지 않는다. */
    @Test
    void deadlineWithoutDateTypeIsIgnored() {
        long broken = insertJob("broken.pdf", "SUCCEEDED");
        insertItem(broken, "FINAL_DEADLINE", false, "DRAFT", "{}",
                "{\"text\": \"마감 미정\", \"normalizedValue\": {}}");
        long normal = insertJob("normal.pdf", "SUCCEEDED");
        insertItem(normal, "FINAL_DEADLINE", false, "DRAFT", date("exact_date", today.plusDays(3), null), null);

        AnalysisJobListResponse response = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20);

        assertThat(response.items()).extracting(Item::jobId, Item::deadline).containsExactlyInAnyOrder(
                tuple(broken, null), tuple(normal, today.plusDays(3).toString()));
    }

    @ParameterizedTest
    @CsvSource({"ambiguous", "first_come_first_served", "relative_deadline"})
    void undatedTypeHasNoDeadline(String dateType) {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT", date(dateType, today.plusDays(3), null), null);

        assertThat(only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20)).deadline()).isNull();
    }

    @Test
    void dateRangeUsesEndDate() {
        long jobId = insertJob("notice.pdf", "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT",
                date("date_range", today.plusDays(1), today.plusDays(6)), null);

        assertThat(only(service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20)).deadline())
                .isEqualTo(today.plusDays(6).toString());
    }

    @Test
    void filterCountsAndKeyword() {
        insertJob("a.pdf", "PROCESSING");
        insertJob("b.pdf", "FAILED");
        insertJob("월세 공고.PDF", "TIMED_OUT");
        long unconfirmed = insertJob("월세 안내.pdf", "SUCCEEDED");
        insertItem(unconfirmed, "PERIOD", false, "DRAFT", null, null);
        long confirmed = insertJob("c.hwp", "SUCCEEDED");
        insertItem(confirmed, "PERIOD", false, "CONFIRMED", null, null);
        insertJob("empty.pdf", "SUCCEEDED");
        long otherUserId = insertUser();
        insertJob(otherUserId, "월세.pdf", "PROCESSING");

        AnalysisJobListResponse all = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20);
        assertThat(all.totalElements()).isEqualTo(6);
        assertThat(all.counts()).isEqualTo(new Counts(6, 1, 2, 1, 2));

        AnalysisJobListResponse failed = service.getJobs(userId, AnalysisJobListFilter.FAILED, null, 0, 20);
        assertThat(failed.items()).extracting(Item::fileName).containsExactlyInAnyOrder("b.pdf", "월세 공고.PDF");
        assertThat(failed.totalElements()).isEqualTo(2);
        assertThat(failed.counts()).isEqualTo(all.counts());

        AnalysisJobListResponse searched = service.getJobs(userId, AnalysisJobListFilter.ALL, " 월세 ", 0, 20);
        assertThat(searched.items()).extracting(Item::fileName).containsExactlyInAnyOrder("월세 공고.PDF", "월세 안내.pdf");
        assertThat(searched.counts()).isEqualTo(new Counts(2, 0, 1, 1, 0));

        assertThat(service.getJobs(userId, AnalysisJobListFilter.ALL, "PDF", 0, 20).totalElements()).isEqualTo(5);
    }

    @Test
    void keywordMatchesFileNameOrTitle() {
        long byTitle = insertJob("notice.pdf", "SUCCEEDED");
        jdbcTemplate.update("UPDATE analysis_jobs SET title = '2026년 청년 Housing 지원 공고' WHERE id = ?", byTitle);
        long byFileName = insertJob("청년 안내.pdf", "SUCCEEDED");
        insertJob("other.pdf", "SUCCEEDED");

        AnalysisJobListResponse searched = service.getJobs(userId, AnalysisJobListFilter.ALL, "청년", 0, 20);
        assertThat(searched.items()).extracting(Item::jobId, Item::title).containsExactlyInAnyOrder(
                tuple(byTitle, "2026년 청년 Housing 지원 공고"), tuple(byFileName, null));

        assertThat(service.getJobs(userId, AnalysisJobListFilter.ALL, "housing", 0, 20).items())
                .extracting(Item::jobId).containsExactly(byTitle);
    }

    @Test
    void unconfirmedJobsComeFirstByDeadline() {
        long newestConfirmed = insertJob("confirmed.pdf", "SUCCEEDED");
        insertItem(newestConfirmed, "PERIOD", false, "CONFIRMED", null, null);
        long processing = insertJob("processing.pdf", "PROCESSING");
        long farUpcoming = unconfirmedJobWithDeadline("far.pdf", today.plusDays(10));
        long noDeadlineNew = unconfirmedJobWithDeadline("none-new.pdf", null);
        long recentlyPassed = unconfirmedJobWithDeadline("passed-recent.pdf", today.minusDays(1));
        long nearUpcoming = unconfirmedJobWithDeadline("near.pdf", today.plusDays(3));
        long longPassed = unconfirmedJobWithDeadline("passed-long.pdf", today.minusDays(5));
        long noDeadlineOld = unconfirmedJobWithDeadline("none-old.pdf", null);
        // insertJob은 나중에 넣을수록 오래된 작업이다.

        AnalysisJobListResponse response = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 20);

        assertThat(response.items()).extracting(Item::jobId).containsExactly(
                nearUpcoming, farUpcoming, recentlyPassed, longPassed, noDeadlineNew, noDeadlineOld,
                newestConfirmed, processing);
    }

    @Test
    void pageIsCutAfterSorting() {
        long first = insertJob("1.pdf", "PROCESSING");
        long second = insertJob("2.pdf", "PROCESSING");
        long third = insertJob("3.pdf", "PROCESSING");

        AnalysisJobListResponse firstPage = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 0, 2);
        AnalysisJobListResponse secondPage = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 1, 2);
        AnalysisJobListResponse emptyPage = service.getJobs(userId, AnalysisJobListFilter.ALL, null, 5, 2);

        assertThat(firstPage.items()).extracting(Item::jobId).containsExactly(first, second);
        assertThat(secondPage.items()).extracting(Item::jobId).containsExactly(third);
        assertThat(secondPage.totalElements()).isEqualTo(3);
        assertThat(emptyPage.items()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "2147483647,100"})
    void invalidPageIsRejected(int page, int size) {
        assertThatThrownBy(() -> service.getJobs(userId, AnalysisJobListFilter.ALL, null, page, size))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST));
    }

    @Test
    void tooLongKeywordIsRejected() {
        assertThatThrownBy(() -> service.getJobs(userId, AnalysisJobListFilter.ALL, "a".repeat(101), 0, 20))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST));
    }

    private long unconfirmedJobWithDeadline(String fileName, LocalDate deadline) {
        long jobId = insertJob(fileName, "SUCCEEDED");
        insertItem(jobId, "FINAL_DEADLINE", false, "DRAFT",
                deadline == null ? null : date("exact_date", deadline, null), null);
        return jobId;
    }

    private Item only(AnalysisJobListResponse response) {
        assertThat(response.items()).hasSize(1);
        return response.items().getFirst();
    }

    private String date(String dateType, LocalDate start, LocalDate end) {
        return "{\"dateType\": \"" + dateType + "\", \"startIso\": " + quoted(start) + ", \"endIso\": " + quoted(end) + "}";
    }

    private String quoted(LocalDate date) {
        return date == null ? "null" : "\"" + date + "\"";
    }

    private long insertUser() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertJob(String fileName, String status) {
        return insertJob(userId, fileName, status);
    }

    /** 나중에 넣은 작업일수록 1분씩 일찍 접수한 것으로 저장한다. */
    private long insertJob(long ownerId, String fileName, String status) {
        Instant createdAt = now.minus(Duration.ofMinutes(++jobSequence));
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, ?, 'PDF', ?, ?, ?, ?)
                """,
                ownerId, fileName, status, Timestamp.from(createdAt), Timestamp.from(createdAt.plusSeconds(180)),
                "PROCESSING".equals(status) ? null : Timestamp.from(createdAt.plusSeconds(60)));
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertAttempt(long jobId, String status) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_attempts (job_id, attempt_no, status, result_schema_version, started_at)
                VALUES (?, 1, ?, '1.0.0', CURRENT_TIMESTAMP(6))
                """,
                jobId, status);
    }

    private long insertChecklist(long jobId) {
        jdbcTemplate.update(
                "INSERT INTO checklists (user_id, job_id, title, created_at) VALUES (?, ?, '체크리스트', CURRENT_TIMESTAMP(6))",
                userId, jobId);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertChecklistItem(long checklistId, long jobId, boolean completed, boolean deleted) {
        long sourceItemId = insertItem(jobId, "REQUIRED_DOCUMENT", false, "CONFIRMED", null, null);
        jdbcTemplate.update(
                """
                INSERT INTO checklist_items (
                    checklist_id, source_item_id, name, completed, sort_order, created_at, updated_at, deleted_at
                ) VALUES (?, ?, '서류', ?, 1, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6),
                    IF(?, CURRENT_TIMESTAMP(6), NULL))
                """,
                checklistId, sourceItemId, completed, deleted);
    }

    private long insertItem(long jobId, String fieldType, boolean excluded, String confirmationStatus,
            String normalizedValue, String editedValue) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, review_note, edited_value,
                    excluded, confirmation_status, created_at, updated_at
                ) VALUES (?, ?, 'AI-1', 1, 'PRESENT', '원문', CAST(? AS JSON), '근거',
                    JSON_OBJECT('locatorType', 'pdf_text'), FALSE, JSON_ARRAY(), NULL, CAST(? AS JSON),
                    ?, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId, fieldType, normalizedValue, editedValue, excluded, confirmationStatus);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertSchedule(long jobId, String type, Instant deadlineAt, boolean allDay, boolean deleted) {
        long sourceItemId = insertItem(jobId, "PERIOD", false, "CONFIRMED", null, null);
        Timestamp timestamp = deadlineAt == null ? null : Timestamp.from(deadlineAt);
        jdbcTemplate.update(
                """
                INSERT INTO schedules (
                    user_id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day,
                    created_at, updated_at, deleted_at
                ) VALUES (?, ?, ?, ?, '일정', ?, ?, ?, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6),
                    IF(?, CURRENT_TIMESTAMP(6), NULL))
                """,
                userId, jobId, sourceItemId, type,
                "PERIOD".equals(type) ? Timestamp.from(now) : null,
                "PERIOD".equals(type) ? Timestamp.from(now.plusSeconds(86400)) : null,
                "DEADLINE".equals(type) ? timestamp : null,
                allDay, deleted);
    }
}
