package com.zette.backend.domain.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse;
import com.zette.backend.domain.admin.repository.UserDailyActivityRepository;
import com.zette.backend.domain.admin.exception.AdminErrorCode;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.entity.AnalysisStat;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.analysis.repository.AnalysisStatRepository;
import com.zette.backend.global.exception.BusinessException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.dao.DataAccessResourceFailureException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminStatisticsServiceTest {

    @Mock
    private AdminUserService adminUserService;

    @Mock
    private AnalysisStatRepository analysisStatRepository;

    @Mock
    private AnalysisJobRepository analysisJobRepository;

    @Mock
    private UserDailyActivityRepository activityRepository;

    @InjectMocks
    private AdminStatisticsService service;

    @Test
    void aggregatesStatsInAsiaSeoulDateRange() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 3);
        AnalysisStat success = stat(AnalysisFileType.PDF, AnalysisJobStatus.SUCCEEDED,
                "2026-10-31T15:00:00Z", "2026-10-31T15:00:20Z");
        AnalysisStat failed = stat(AnalysisFileType.PDF, AnalysisJobStatus.FAILED,
                "2026-11-02T00:00:00Z", "2026-11-02T00:01:30Z");
        when(failed.getFailureCode()).thenReturn(AnalysisFailureCode.OCR_FAILED);
        when(analysisStatRepository.findAllByCreatedAtGreaterThanEqualAndCreatedAtLessThan(any(), any()))
                .thenReturn(List.of(success, failed));
        when(analysisJobRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatus(
                any(), any(), eq(AnalysisJobStatus.PROCESSING))).thenReturn(1L);
        when(analysisJobRepository.findAllByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatus(
                any(), any(), eq(AnalysisJobStatus.PROCESSING))).thenReturn(List.of());
        when(analysisJobRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatusAndFileType(
                any(), any(), eq(AnalysisJobStatus.PROCESSING), any())).thenReturn(0L);
        when(activityRepository.countActiveUsers(from, to)).thenReturn(2L);

        AdminStatisticsResponse result = service.getStatistics(10L, from, to);

        assertThat(result.timezone()).isEqualTo("Asia/Seoul");
        assertThat(result.usage().activeUserCount()).isEqualTo(2);
        assertThat(result.analysis().requestCount()).isEqualTo(3);
        assertThat(result.analysis().succeededCount()).isEqualTo(1);
        assertThat(result.analysis().failedCount()).isEqualTo(1);
        assertThat(result.analysis().processingCount()).isEqualTo(1);
        assertThat(result.analysis().successRate()).isEqualTo(0.5);
        assertThat(result.analysis().durationMs().p50()).isEqualTo(20_000L);
        assertThat(result.analysis().durationMs().p95()).isEqualTo(20_000L);
        assertThat(result.analysis().byFileType().get(0).durationMs().p50()).isEqualTo(20_000L);
        assertThat(result.analysis().byFileType().get(0).durationMs().p95()).isEqualTo(20_000L);
        assertThat(result.analysis().daily())
                .extracting(AdminStatisticsResponse.DailyAnalysis::requestCount)
                .containsExactly(1L, 1L, 0L);
        assertThat(result.analysis().failureByCode())
                .containsExactly(new AdminStatisticsResponse.FailureAnalysis(
                        AnalysisFailureCode.OCR_FAILED, 1L));
        assertThat(result.hasData()).isTrue();
    }

    @Test
    void rejectsDateRangeLongerThan366Days() {
        assertThatThrownBy(() -> service.getStatistics(
                10L, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("요청 값을 확인해 주세요.");
    }

    @Test
    void convertsStatisticsRepositoryFailureToServiceUnavailable() {
        when(analysisStatRepository.findAllByCreatedAtGreaterThanEqualAndCreatedAtLessThan(any(), any()))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));

        assertThatThrownBy(() -> service.getStatistics(
                10L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 1)))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).errorCode())
                .isEqualTo(AdminErrorCode.STATISTICS_UNAVAILABLE);
    }

    private AnalysisStat stat(
            AnalysisFileType fileType, AnalysisJobStatus status, String createdAt, String completedAt) {
        AnalysisStat stat = org.mockito.Mockito.mock(AnalysisStat.class);
        when(stat.getFileType()).thenReturn(fileType);
        when(stat.getStatus()).thenReturn(status);
        when(stat.getCreatedAt()).thenReturn(Instant.parse(createdAt));
        if (status == AnalysisJobStatus.SUCCEEDED) {
            when(stat.getCompletedAt()).thenReturn(Instant.parse(completedAt));
        }
        return stat;
    }
}
