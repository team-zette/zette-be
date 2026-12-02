package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.entity.ReuploadGuide;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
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
class AnalysisJobServiceTest {

    @Autowired
    private AnalysisJobService analysisJobService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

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

        Long jobId = analysisJobService.createJob(ownerId, "공고문.PNG").jobId();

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
        Long jobId = analysisJobService.createJob(ownerId, "a.pdf").jobId();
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
        assertThat(response.failure().code()).isEqualTo(AnalysisFailureCode.DOCUMENT_UNREADABLE);
        assertThat(response.failure().message()).isEqualTo("문서를 읽을 수 없습니다. 다른 파일로 다시 업로드해 주세요.");
        assertThat(response.failure().reuploadGuide()).isEqualTo(ReuploadGuide.USE_DIFFERENT_FILE);
    }

    @Test
    void otherUsersJobIsNotFound() {
        Long jobId = analysisJobService.createJob(ownerId, "a.pdf").jobId();

        assertThat(analysisJobService.getJob(ownerId, jobId).failure()).isNull();
        assertThatThrownBy(() -> analysisJobService.getJob(otherUserId, jobId))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void listReturnsOnlyOwnJobsNewestFirst() {
        Long first = analysisJobService.createJob(ownerId, "1.pdf").jobId();
        Long second = analysisJobService.createJob(ownerId, "2.pdf").jobId();
        Long third = analysisJobService.createJob(ownerId, "3.pdf").jobId();
        analysisJobService.createJob(otherUserId, "other.pdf");

        AnalysisJobListResponse firstPage = analysisJobService.getJobs(ownerId, 0, 2);
        AnalysisJobListResponse secondPage = analysisJobService.getJobs(ownerId, 1, 2);

        assertThat(firstPage.items()).extracting(AnalysisJobListResponse.Item::jobId).containsExactly(third, second);
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(secondPage.items()).extracting(AnalysisJobListResponse.Item::jobId).containsExactly(first);
        assertThat(secondPage.page()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "2147483647,100"})
    void invalidPageIsRejected(int page, int size) {
        assertThatThrownBy(() -> analysisJobService.getJobs(ownerId, page, size))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST));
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
