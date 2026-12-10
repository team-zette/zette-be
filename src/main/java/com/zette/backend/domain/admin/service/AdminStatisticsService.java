package com.zette.backend.domain.admin.service;

import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.Analysis;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.DurationMs;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.FileTypeAnalysis;
import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse.Usage;
import com.zette.backend.domain.admin.exception.AdminErrorCode;
import com.zette.backend.domain.admin.repository.UserDailyActivityRepository;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.entity.AnalysisStat;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.analysis.repository.AnalysisStatRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AdminStatisticsService {

    private static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");
    private static final String TIMEZONE = "Asia/Seoul";

    private final AdminUserService adminUserService;
    private final AnalysisStatRepository analysisStatRepository;
    private final AnalysisJobRepository analysisJobRepository;
    private final UserDailyActivityRepository activityRepository;

    public AdminStatisticsService(
            AdminUserService adminUserService,
            AnalysisStatRepository analysisStatRepository,
            AnalysisJobRepository analysisJobRepository,
            UserDailyActivityRepository activityRepository) {
        this.adminUserService = adminUserService;
        this.analysisStatRepository = analysisStatRepository;
        this.analysisJobRepository = analysisJobRepository;
        this.activityRepository = activityRepository;
    }

    public AdminStatisticsResponse getStatistics(Long adminUserId, LocalDate from, LocalDate to) {
        adminUserService.requireAdmin(adminUserId);
        validateRange(from, to);
        Instant rangeStart = from.atStartOfDay(SERVICE_TIME_ZONE).toInstant();
        Instant rangeEnd = to.plusDays(1).atStartOfDay(SERVICE_TIME_ZONE).toInstant();
        try {
            return getStatisticsFromRepositories(from, to, rangeStart, rangeEnd);
        } catch (DataAccessException exception) {
            throw new BusinessException(AdminErrorCode.STATISTICS_UNAVAILABLE);
        }
    }

    private AdminStatisticsResponse getStatisticsFromRepositories(
            LocalDate from, LocalDate to, Instant rangeStart, Instant rangeEnd) {
        List<AnalysisStat> stats = analysisStatRepository
                .findAllByCreatedAtGreaterThanEqualAndCreatedAtLessThan(rangeStart, rangeEnd);
        Map<AnalysisFileType, List<AnalysisStat>> byFileType = new EnumMap<>(AnalysisFileType.class);
        for (AnalysisStat stat : stats) {
            byFileType.computeIfAbsent(stat.getFileType(), ignored -> new ArrayList<>()).add(stat);
        }
        long processingCount = analysisJobRepository
                .countByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatus(
                        rangeStart, rangeEnd, AnalysisJobStatus.PROCESSING);
        long succeededCount = count(stats, AnalysisJobStatus.SUCCEEDED);
        long failedCount = count(stats, AnalysisJobStatus.FAILED);
        long timedOutCount = count(stats, AnalysisJobStatus.TIMED_OUT);
        long requestCount = stats.size() + processingCount;
        long denominator = succeededCount + failedCount + timedOutCount;
        Double successRate = denominator == 0 ? null : (double) succeededCount / denominator;
        List<FileTypeAnalysis> fileTypeAnalysis = List.of(AnalysisFileType.values()).stream()
                .map(type -> toFileTypeAnalysis(type, byFileType.getOrDefault(type, List.of()),
                        processingCountFor(type, rangeStart, rangeEnd)))
                .toList();
        long activeUserCount = activityRepository.countDistinctUserIdByActivityDateBetween(from, to);
        boolean hasData = requestCount > 0 || activeUserCount > 0;
        return new AdminStatisticsResponse(
                from,
                to,
                TIMEZONE,
                new Usage(activeUserCount),
                new Analysis(
                        requestCount,
                        succeededCount,
                        failedCount,
                        timedOutCount,
                        processingCount,
                        successRate,
                        denominator,
                        duration(stats),
                        fileTypeAnalysis),
                hasData);
    }

    private long processingCountFor(AnalysisFileType type, Instant rangeStart, Instant rangeEnd) {
        return analysisJobRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatusAndFileType(
                rangeStart, rangeEnd, AnalysisJobStatus.PROCESSING, type);
    }

    private FileTypeAnalysis toFileTypeAnalysis(
            AnalysisFileType type, List<AnalysisStat> stats, long processingCount) {
        long succeeded = count(stats, AnalysisJobStatus.SUCCEEDED);
        long failed = count(stats, AnalysisJobStatus.FAILED);
        long timedOut = count(stats, AnalysisJobStatus.TIMED_OUT);
        return new FileTypeAnalysis(type, stats.size() + processingCount, succeeded, failed, timedOut, processingCount);
    }

    private DurationMs duration(List<AnalysisStat> stats) {
        List<Long> durations = stats.stream()
                .map(stat -> Duration.between(stat.getCreatedAt(), stat.getCompletedAt()).toMillis())
                .sorted(Comparator.naturalOrder())
                .toList();
        if (durations.isEmpty()) {
            return new DurationMs(null, null);
        }
        return new DurationMs(percentile(durations, 0.50), percentile(durations, 0.95));
    }

    private long percentile(List<Long> values, double percentile) {
        int index = (int) Math.ceil(values.size() * percentile) - 1;
        return values.get(Math.max(0, index));
    }

    private long count(List<AnalysisStat> stats, AnalysisJobStatus status) {
        return stats.stream().filter(stat -> stat.getStatus() == status).count();
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)
                || ChronoUnit.DAYS.between(from, to) + 1 > 366) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
    }
}
