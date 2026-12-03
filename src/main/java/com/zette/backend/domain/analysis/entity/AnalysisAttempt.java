package com.zette.backend.domain.analysis.entity;

import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.ExecutionMetadata;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** AI 호출 1회의 기록. ID를 AI에 {@code attempt_id}로 보낸다. */
@Entity
@Table(name = "analysis_attempts")
public class AnalysisAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false, updatable = false)
    private Long jobId;

    @Column(name = "attempt_no", nullable = false, updatable = false)
    private int attemptNo;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private AnalysisAttemptStatus status;

    @Column(name = "result_schema_version", nullable = false, updatable = false, length = 20)
    private String resultSchemaVersion;

    @Column(name = "ai_error_code", length = 100)
    private String aiErrorCode;

    @Column(name = "integration_error_code", length = 100)
    private String integrationErrorCode;

    @Column(name = "retryable")
    private Boolean retryable;

    @Column(name = "requires_reupload")
    private Boolean requiresReupload;

    @Column(name = "failed_stage", length = 50)
    private String failedStage;

    @Column(name = "analysis_version", length = 50)
    private String analysisVersion;

    @Column(name = "gemini_model_id", length = 100)
    private String geminiModelId;

    @Column(name = "preprocessing_version", length = 50)
    private String preprocessingVersion;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "stage_durations")
    private String stageDurations;

    @Column(name = "total_duration_ms")
    private Long totalDurationMs;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "finished_at")
    private Instant finishedAt;

    protected AnalysisAttempt() {
    }

    public static AnalysisAttempt start(Long jobId, int attemptNo, String resultSchemaVersion, Instant startedAt) {
        AnalysisAttempt attempt = new AnalysisAttempt();
        attempt.jobId = jobId;
        attempt.attemptNo = attemptNo;
        attempt.status = AnalysisAttemptStatus.RUNNING;
        attempt.resultSchemaVersion = resultSchemaVersion;
        attempt.startedAt = startedAt.truncatedTo(ChronoUnit.MICROS);
        return attempt;
    }

    public void finish(AnalysisAttemptStatus status, Instant finishedAt) {
        this.status = status;
        this.finishedAt = finishedAt.truncatedTo(ChronoUnit.MICROS);
    }

    public void recordFailure(AnalysisFailure failure) {
        this.aiErrorCode = failure.aiErrorCode();
        this.integrationErrorCode = failure.integrationErrorCode();
        this.retryable = failure.retryable();
        this.requiresReupload = failure.requiresReupload();
        this.failedStage = failure.failedStage();
    }

    public void recordMetadata(ExecutionMetadata metadata) {
        if (metadata == null) {
            return;
        }
        this.analysisVersion = metadata.analysisVersion();
        this.geminiModelId = metadata.geminiModelId();
        this.preprocessingVersion = metadata.preprocessingVersion();
        this.inputTokens = metadata.inputTokens();
        this.stageDurations = metadata.stageDurations() == null ? null : metadata.stageDurations().toString();
        this.totalDurationMs = metadata.totalDurationMs();
    }

    public Long getId() {
        return id;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public AnalysisAttemptStatus getStatus() {
        return status;
    }
}
