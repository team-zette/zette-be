package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisProcessingStage;
import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.entity.ReuploadGuide;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.exception.ServiceBusyException;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest(properties = "zette.analysis.temp-dir=build/tmp/analysis-test")
@Transactional
class AnalysisJobServiceTest {

    @Autowired
    private AnalysisJobService analysisJobService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private AnalysisFileStorage analysisFileStorage;

    @MockitoBean
    private AnalysisExecutor analysisExecutor;

    private Long ownerId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        ownerId = insertUser();
        otherUserId = insertUser();
    }

    @Test
    void createdJobIsStoredWithThreeMinuteDeadline() {
        Instant before = Instant.now();

        Long jobId = analysisJobService.createJob(ownerId, file("공고문.PNG")).jobId();

        entityManager.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM analysis_jobs WHERE id = ?", jobId);
        Instant createdAt = ((Timestamp) row.get("created_at")).toInstant();
        Instant deadlineAt = ((Timestamp) row.get("deadline_at")).toInstant();
        assertThat(row)
                .containsEntry("user_id", ownerId)
                .containsEntry("file_name", "공고문.PNG")
                .containsEntry("file_type", "IMAGE")
                .containsEntry("status", "PROCESSING");
        // JPA로 저장한 시각이 JdbcTemplate과 DB 기준으로도 같은 시각이어야 한다. (시간대 9시간 오차 방지)
        assertThat(createdAt).isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT UNIX_TIMESTAMP(created_at) FROM analysis_jobs WHERE id = ?", Double.class, jobId))
                .isBetween(before.getEpochSecond() - 1.0, Instant.now().getEpochSecond() + 1.0);
        assertThat(Duration.between(createdAt, deadlineAt)).isEqualTo(Duration.ofMinutes(3));
    }

    @Test
    void failedJobIncludesFailure() {
        Long jobId = analysisJobService.createJob(ownerId, file("a.pdf")).jobId();
        entityManager.flush();
        jdbcTemplate.update(
                """
                UPDATE analysis_jobs
                SET status = 'FAILED', failure_code = 'DOCUMENT_UNREADABLE', reupload_guide = 'USE_DIFFERENT_FILE',
                    completed_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                """,
                jobId);
        entityManager.clear();

        AnalysisJobResponse response = analysisJobService.getJob(ownerId, jobId);

        assertThat(response.status()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(response.completedAt()).isNotNull();
        assertThat(response.title()).isNull();
        assertThat(response.failure().code()).isEqualTo(AnalysisFailureCode.DOCUMENT_UNREADABLE);
        assertThat(response.failure().message()).isEqualTo("문서를 읽을 수 없습니다. 다른 파일로 다시 업로드해 주세요.");
        assertThat(response.failure().reuploadGuide()).isEqualTo(ReuploadGuide.USE_DIFFERENT_FILE);
    }

    /** 실행 중인 시도가 없으면 대기, 있으면 분석 중. 끝난 작업은 단계가 없다. */
    @Test
    void processingStageFollowsRunningAttempt() {
        long jobId = insertJob(ownerId, "PROCESSING");

        assertThat(analysisJobService.getJob(ownerId, jobId).processingStage())
                .isEqualTo(AnalysisProcessingStage.QUEUED);

        insertAttempt(jobId, "RUNNING");
        assertThat(analysisJobService.getJob(ownerId, jobId).processingStage())
                .isEqualTo(AnalysisProcessingStage.ANALYZING);

        jdbcTemplate.update("UPDATE analysis_attempts SET status = 'SUCCEEDED' WHERE job_id = ?", jobId);
        jdbcTemplate.update(
                "UPDATE analysis_jobs SET status = 'SUCCEEDED', completed_at = CURRENT_TIMESTAMP(6) WHERE id = ?",
                jobId);
        entityManager.clear();
        assertThat(analysisJobService.getJob(ownerId, jobId).processingStage()).isNull();
    }

    @Test
    void otherUsersJobIsNotFound() {
        Long jobId = analysisJobService.createJob(ownerId, file("a.pdf")).jobId();

        assertThat(analysisJobService.getJob(ownerId, jobId).failure()).isNull();
        assertThatThrownBy(() -> analysisJobService.getJob(otherUserId, jobId))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void acceptedFileIsStoredAndSubmitted() throws Exception {
        Long jobId = analysisJobService.createJob(ownerId, file("a.pdf")).jobId();

        assertThat(analysisFileStorage.pathOf(jobId)).hasContent("content");
        InOrder inOrder = inOrder(analysisExecutor);
        inOrder.verify(analysisExecutor).reserve();
        inOrder.verify(analysisExecutor).submit(jobId);
        verify(analysisExecutor, never()).release();
    }

    @Test
    void busyServerDoesNotCreateJob() {
        doThrow(new ServiceBusyException(AnalysisErrorCode.ANALYSIS_BUSY, Duration.ofSeconds(30)))
                .when(analysisExecutor).reserve();

        assertThatThrownBy(() -> analysisJobService.createJob(ownerId, file("a.pdf")))
                .isInstanceOf(ServiceBusyException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM analysis_jobs WHERE user_id = ?", Long.class, ownerId)).isZero();
        verify(analysisExecutor, never()).submit(anyLong());
    }

    @Test
    void slotIsReleasedWhenJobCannotBeCreated() {
        long missingUserId = Long.MAX_VALUE;

        assertThatThrownBy(() -> analysisJobService.createJob(missingUserId, file("a.pdf")))
                .isInstanceOf(RuntimeException.class);

        verify(analysisExecutor).release();
        verify(analysisExecutor, never()).submit(anyLong());
    }

    /** 작업 하나를 지우면 하위 데이터는 연쇄 삭제되고, 다른 작업과 익명 통계는 남는다. */
    @Test
    void deleteRemovesJobAndRelatedDataButKeepsStats() {
        long jobId = insertJob(ownerId, "SUCCEEDED");
        long itemId = insertItem(jobId);
        insertRelatedRows(jobId, itemId);
        long otherJobId = insertJob(ownerId, "SUCCEEDED");
        insertRelatedRows(otherJobId, insertItem(otherJobId));
        jdbcTemplate.update(
                """
                INSERT INTO analysis_stats (file_type, status, created_at, completed_at)
                VALUES ('PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        long statsBefore = count("analysis_stats", "1 = 1");

        analysisJobService.deleteJob(ownerId, jobId);
        entityManager.flush();

        for (String table : List.of("analysis_attempts", "analysis_items", "checklists", "schedules", "pending_changes")) {
            assertThat(count(table, "job_id = " + jobId)).as(table).isZero();
            assertThat(count(table, "job_id = " + otherJobId)).as(table).isEqualTo(1);
        }
        assertThat(count("checklist_items", "source_item_id = " + itemId)).isZero();
        assertThat(count("analysis_jobs", "id = " + jobId)).isZero();
        assertThat(count("analysis_jobs", "id = " + otherJobId)).isEqualTo(1);
        assertThat(count("analysis_stats", "1 = 1")).isEqualTo(statsBefore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAILED", "TIMED_OUT"})
    void finishedJobCanBeDeleted(String status) {
        long jobId = insertJob(ownerId, status);

        analysisJobService.deleteJob(ownerId, jobId);
        entityManager.flush();

        assertThat(count("analysis_jobs", "id = " + jobId)).isZero();
    }

    @Test
    void processingJobCannotBeDeleted() {
        long jobId = insertJob(ownerId, "PROCESSING");

        assertThatThrownBy(() -> analysisJobService.deleteJob(ownerId, jobId))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(AnalysisErrorCode.ANALYSIS_IN_PROGRESS));
        assertThat(count("analysis_jobs", "id = " + jobId)).isEqualTo(1);
    }

    @Test
    void otherUsersOrDeletedJobIsNotFound() {
        long jobId = insertJob(ownerId, "SUCCEEDED");

        assertThatThrownBy(() -> analysisJobService.deleteJob(otherUserId, jobId))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        assertThat(count("analysis_jobs", "id = " + jobId)).isEqualTo(1);

        analysisJobService.deleteJob(ownerId, jobId);
        entityManager.flush();
        entityManager.clear();
        assertThatThrownBy(() -> analysisJobService.deleteJob(ownerId, jobId))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void leftoverTempFileIsDeleted() throws Exception {
        long jobId = insertJob(ownerId, "TIMED_OUT");
        Files.createDirectories(analysisFileStorage.pathOf(jobId).getParent());
        Files.writeString(analysisFileStorage.pathOf(jobId), "content");

        analysisJobService.deleteJob(ownerId, jobId);

        assertThat(analysisFileStorage.pathOf(jobId)).doesNotExist();
    }

    @AfterEach
    void deleteFiles() {
        analysisFileStorage.deleteOlderThan(Instant.now().plusSeconds(60));
    }

    private MockMultipartFile file(String fileName) {
        return new MockMultipartFile("file", fileName, null, "content".getBytes());
    }

    private void insertAttempt(long jobId, String status) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_attempts (job_id, attempt_no, status, result_schema_version, started_at)
                VALUES (?, 1, ?, '1.0.0', CURRENT_TIMESTAMP(6))
                """,
                jobId, status);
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

    private long insertItem(long jobId) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, evidence_quote,
                    source_location, review_required, review_reasons, excluded, confirmation_status,
                    confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES (?, 'REQUIRED_DOCUMENT', 'AI-1', 1, 'PRESENT', '등본', '근거', JSON_OBJECT(), FALSE,
                    JSON_ARRAY(), FALSE, 'CONFIRMED', JSON_OBJECT('text', '등본'), CURRENT_TIMESTAMP(6),
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 시도 기록, 체크리스트(항목 1개), 일정, 반영 대기 변경을 1개씩 만든다. */
    private void insertRelatedRows(long jobId, long itemId) {
        long userId = jdbcTemplate.queryForObject("SELECT user_id FROM analysis_jobs WHERE id = ?", Long.class, jobId);
        jdbcTemplate.update(
                """
                INSERT INTO analysis_attempts (job_id, attempt_no, status, result_schema_version, started_at)
                VALUES (?, 1, 'SUCCEEDED', '1.0.0', CURRENT_TIMESTAMP(6))
                """,
                jobId);
        jdbcTemplate.update(
                "INSERT INTO checklists (user_id, job_id, title, created_at) VALUES (?, ?, 'notice.pdf', CURRENT_TIMESTAMP(6))",
                userId, jobId);
        long checklistId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO checklist_items (checklist_id, source_item_id, name, completed, sort_order, created_at, updated_at)
                VALUES (?, ?, '등본', FALSE, 1, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                checklistId, itemId);
        jdbcTemplate.update(
                """
                INSERT INTO schedules (user_id, job_id, source_item_id, type, name, all_day, created_at, updated_at)
                VALUES (?, ?, ?, 'DEADLINE', '마감', TRUE, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                userId, jobId, itemId);
        jdbcTemplate.update(
                """
                INSERT INTO pending_changes (job_id, source_item_id, target_type, change_type, status, created_at)
                VALUES (?, ?, 'CHECKLIST_ITEM', 'UPDATE', 'PENDING', CURRENT_TIMESTAMP(6))
                """,
                jobId, itemId);
    }

    private long count(String table, String condition) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + condition, Long.class);
    }

    private Long insertUser() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
