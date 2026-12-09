package com.zette.backend.domain.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.service.AnalysisFileStorage;
import com.zette.backend.domain.analysis.service.AnalysisRecorder;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("local")
@SpringBootTest(properties = "zette.analysis.temp-dir=build/tmp/member-account-deletion-test")
@SuppressWarnings({"rawtypes", "unchecked"})
class MemberAccountDeletionServiceTest {

    private static final String PROVIDER_USER_ID = "google-sub-29";

    @Autowired
    private MemberAccountDeletionService service;

    @Autowired
    private AnalysisRecorder analysisRecorder;

    @Autowired
    private AnalysisFileStorage analysisFileStorage;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    @SuppressWarnings("rawtypes")
    private FindByIndexNameSessionRepository sessionRepository;

    private Long userId;
    private Long checklistItemId;
    private long initialStatsCount;
    private final List<String> sessionIds = new ArrayList<>();
    private final List<Long> statIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        initialStatsCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM analysis_stats", Long.class);
        userId = insertUser();
        jdbcTemplate.update(
                """
                INSERT INTO user_oauth_accounts (user_id, provider, provider_user_id, created_at)
                VALUES (?, 'GOOGLE', ?, CURRENT_TIMESTAMP(6))
                """,
                userId, PROVIDER_USER_ID);
    }

    @AfterEach
    void cleanUp() {
        sessionIds.forEach(sessionRepository::deleteById);
        if (userId != null) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        statIds.forEach(statId -> jdbcTemplate.update("DELETE FROM analysis_stats WHERE id = ?", statId));
        analysisFileStorage.deleteOlderThan(Instant.now().plusSeconds(60));
        SecurityContextHolder.clearContext();
    }

    @Test
    void deletesUserDataAndSessionsButKeepsStatistics() throws IOException {
        long jobId = insertProcessingJob();
        insertAnalysisData(jobId);
        insertStat();
        Files.writeString(analysisFileStorage.pathOf(jobId), "temporary document");
        String currentSessionId = createSession();
        String anotherSessionId = createSession();

        service.deleteAccount(userId, currentSessionId);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Long.class, userId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM user_oauth_accounts WHERE user_id = ?", Long.class, userId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM analysis_jobs WHERE id = ?", Long.class, jobId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM analysis_attempts WHERE job_id = ?", Long.class, jobId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM analysis_items WHERE job_id = ?", Long.class, jobId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM checklists WHERE job_id = ?", Long.class, jobId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM checklist_items WHERE id = ?", Long.class, checklistItemId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM schedules WHERE job_id = ?", Long.class, jobId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM pending_changes WHERE job_id = ?", Long.class, jobId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM analysis_stats", Long.class))
                .isEqualTo(initialStatsCount + 1);
        assertThat(sessionRepository.findById(currentSessionId)).isNull();
        assertThat(sessionRepository.findById(anotherSessionId)).isNull();
        assertThat(Files.exists(analysisFileStorage.pathOf(jobId))).isFalse();
        assertThat(analysisRecorder.succeed(jobId, 999L, List.of(), null, null)).isFalse();
    }

    @Test
    void missingUserCannotBeDeleted() {
        assertThatThrownBy(() -> service.deleteAccount(Long.MAX_VALUE, null))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    private long insertUser() {
        jdbcTemplate.update(
                """
                INSERT INTO users (email, name, role, status, created_at, updated_at)
                VALUES ('user-29@example.com', '탈퇴 테스트', 'USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertProcessingJob() {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs
                    (user_id, file_name, file_type, status, created_at, deadline_at)
                VALUES (?, 'delete-test.pdf', 'PDF', 'PROCESSING', CURRENT_TIMESTAMP(6),
                        DATE_ADD(CURRENT_TIMESTAMP(6), INTERVAL 3 MINUTE))
                """,
                userId);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertAnalysisData(long jobId) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_attempts
                    (job_id, attempt_no, status, result_schema_version, started_at)
                VALUES (?, 1, 'RUNNING', '1.0.0', CURRENT_TIMESTAMP(6))
                """,
                jobId);
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items
                    (job_id, field_type, ai_item_id, sort_order, item_status, source_value,
                     normalized_value, evidence_quote, source_location, review_required, review_reasons,
                     excluded, confirmation_status, created_at, updated_at)
                VALUES (?, 'REQUIRED_DOCUMENT', 'ai-delete-29', 1, 'EXTRACTED', '등본',
                        NULL, '등본을 제출하세요', '{}', FALSE, '[]', FALSE, 'DRAFT',
                        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId);
        long itemId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO checklists (user_id, job_id, title, created_at)
                VALUES (?, ?, 'delete-test.pdf', CURRENT_TIMESTAMP(6))
                """,
                userId, jobId);
        long checklistId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO checklist_items
                    (checklist_id, source_item_id, name, completed, sort_order, created_at, updated_at)
                VALUES (?, ?, '등본', FALSE, 1, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                checklistId, itemId);
        checklistItemId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO schedules
                    (user_id, job_id, source_item_id, type, name, all_day, created_at, updated_at)
                VALUES (?, ?, ?, 'DEADLINE', '등본 제출', TRUE, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                userId, jobId, itemId);
        long scheduleId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                """
                INSERT INTO pending_changes
                    (job_id, source_item_id, checklist_item_id, schedule_id, target_type,
                     change_type, status, created_at)
                VALUES (?, ?, ?, ?, 'CHECKLIST', 'UPDATE', 'PENDING', CURRENT_TIMESTAMP(6))
                """,
                jobId, itemId, checklistItemId, scheduleId);
    }

    private void insertStat() {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_stats (file_type, status, created_at, completed_at)
                VALUES ('PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        statIds.add(jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class));
    }

    private String createSession() {
        Session session = sessionRepository.createSession();
        SecurityContext context = new SecurityContextImpl(
                new UsernamePasswordAuthenticationToken(PROVIDER_USER_ID, "N/A"));
        session.setAttribute("SPRING_SECURITY_CONTEXT", context);
        sessionRepository.save(session);
        sessionIds.add(session.getId());
        return session.getId();
    }
}
