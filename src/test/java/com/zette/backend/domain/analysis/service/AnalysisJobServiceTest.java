package com.zette.backend.domain.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
        assertThat(response.failure().code()).isEqualTo(AnalysisFailureCode.DOCUMENT_UNREADABLE);
        assertThat(response.failure().message()).isEqualTo("문서를 읽을 수 없습니다. 다른 파일로 다시 업로드해 주세요.");
        assertThat(response.failure().reuploadGuide()).isEqualTo(ReuploadGuide.USE_DIFFERENT_FILE);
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
    void listReturnsOnlyOwnJobsNewestFirst() {
        Long first = analysisJobService.createJob(ownerId, file("1.pdf")).jobId();
        Long second = analysisJobService.createJob(ownerId, file("2.pdf")).jobId();
        Long third = analysisJobService.createJob(ownerId, file("3.pdf")).jobId();
        analysisJobService.createJob(otherUserId, file("other.pdf"));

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

        assertThat(analysisJobService.getJobs(ownerId, 0, 20).totalElements()).isZero();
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

    @AfterEach
    void deleteFiles() {
        analysisFileStorage.deleteOlderThan(Instant.now().plusSeconds(60));
    }

    private MockMultipartFile file(String fileName) {
        return new MockMultipartFile("file", fileName, null, "content".getBytes());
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
