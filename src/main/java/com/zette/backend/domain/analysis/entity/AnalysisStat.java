package com.zette.backend.domain.analysis.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 종료된 작업의 통계. 작업을 삭제해도 남도록 사용자·작업 ID와 파일명은 저장하지 않는다. */
@Entity
@Table(name = "analysis_stats")
public class AnalysisStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "file_type", nullable = false, length = 20)
    private AnalysisFileType fileType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private AnalysisJobStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "failure_code", length = 100)
    private AnalysisFailureCode failureCode;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    protected AnalysisStat() {
    }

    public static AnalysisStat of(AnalysisJob finishedJob) {
        AnalysisStat stat = new AnalysisStat();
        stat.fileType = finishedJob.getFileType();
        stat.status = finishedJob.getStatus();
        stat.failureCode = finishedJob.getFailureCode();
        stat.createdAt = finishedJob.getCreatedAt();
        stat.completedAt = finishedJob.getCompletedAt();
        return stat;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
