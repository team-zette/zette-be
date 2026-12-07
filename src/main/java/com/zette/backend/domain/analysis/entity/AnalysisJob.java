package com.zette.backend.domain.analysis.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 문서 분석 작업.
 *
 * <p>{@code schedules_generated_at}은 일정 도메인이 직접 갱신하므로, 덮어쓰지 않도록 매핑하지 않는다.
 *
 * <p>시각 칼럼은 {@code SqlTypes.TIMESTAMP}로 고정한다. 일정 도메인의 {@code JdbcTemplate}과 같은 방식으로
 * 저장해야 DB 접속 시간대(Asia/Seoul)에서 같은 시각으로 읽힌다.
 */
@Entity
@Table(name = "analysis_jobs")
public class AnalysisJob {

    private static final Duration ANALYSIS_TIME_LIMIT = Duration.ofMinutes(3);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "file_name", nullable = false, updatable = false)
    private String fileName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "file_type", nullable = false, updatable = false, length = 20)
    private AnalysisFileType fileType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private AnalysisJobStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "failure_code", length = 100)
    private AnalysisFailureCode failureCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "reupload_guide", length = 50)
    private ReuploadGuide reuploadGuide;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "deadline_at", nullable = false, updatable = false)
    private Instant deadlineAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "completed_at")
    private Instant completedAt;

    protected AnalysisJob() {
    }

    /** 접수한 작업을 만든다. 마감은 접수 시각 + 3분이며 재시도해도 바뀌지 않는다. */
    public static AnalysisJob accept(Long userId, String fileName, AnalysisFileType fileType, Instant acceptedAt) {
        AnalysisJob job = new AnalysisJob();
        job.userId = userId;
        job.fileName = fileName;
        job.fileType = fileType;
        job.status = AnalysisJobStatus.PROCESSING;
        job.createdAt = acceptedAt.truncatedTo(ChronoUnit.MICROS);
        job.deadlineAt = job.createdAt.plus(ANALYSIS_TIME_LIMIT);
        return job;
    }

    public boolean isProcessing() {
        return status == AnalysisJobStatus.PROCESSING;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(deadlineAt);
    }

    public void succeed(Instant now) {
        complete(AnalysisJobStatus.SUCCEEDED, now);
    }

    public void fail(AnalysisFailureCode failureCode, ReuploadGuide reuploadGuide, Instant now) {
        this.failureCode = failureCode;
        this.reuploadGuide = reuploadGuide;
        complete(
                failureCode == AnalysisFailureCode.ANALYSIS_TIMED_OUT
                        ? AnalysisJobStatus.TIMED_OUT
                        : AnalysisJobStatus.FAILED,
                now);
    }

    private void complete(AnalysisJobStatus finalStatus, Instant now) {
        if (!isProcessing()) {
            throw new IllegalStateException("이미 종료된 분석 작업입니다. jobId=" + id);
        }
        this.status = finalStatus;
        this.completedAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() {
        return id;
    }

    public String getFileName() {
        return fileName;
    }

    public AnalysisFileType getFileType() {
        return fileType;
    }

    public AnalysisJobStatus getStatus() {
        return status;
    }

    public AnalysisFailureCode getFailureCode() {
        return failureCode;
    }

    public ReuploadGuide getReuploadGuide() {
        return reuploadGuide;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDeadlineAt() {
        return deadlineAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
