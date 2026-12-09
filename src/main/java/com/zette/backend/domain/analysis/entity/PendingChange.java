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
import java.time.temporal.ChronoUnit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 재확정으로 생긴, 체크리스트 항목·일정에 아직 반영하지 않은 변경. 사용자가 반영 또는 무시를 고른다.
 * 처리한 변경은 지우지 않고 상태와 처리 시각을 남긴다.
 */
@Entity
@Table(name = "pending_changes")
public class PendingChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false, updatable = false)
    private Long jobId;

    @Column(name = "source_item_id", nullable = false, updatable = false)
    private Long sourceItemId;

    @Column(name = "checklist_item_id", updatable = false)
    private Long checklistItemId;

    @Column(name = "schedule_id", updatable = false)
    private Long scheduleId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "target_type", nullable = false, updatable = false, length = 20)
    private PendingChangeTargetType targetType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "change_type", nullable = false, updatable = false, length = 20)
    private PendingChangeType changeType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_value", updatable = false)
    private String beforeValue;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_value", updatable = false)
    private String afterValue;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private PendingChangeStatus status;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected PendingChange() {
    }

    public static PendingChange forChecklistItem(Long jobId, Long sourceItemId, Long checklistItemId,
            PendingChangeType changeType, String beforeValue, String afterValue, Instant now) {
        PendingChange change = create(jobId, sourceItemId, changeType, beforeValue, afterValue, now);
        change.targetType = PendingChangeTargetType.CHECKLIST_ITEM;
        change.checklistItemId = checklistItemId;
        return change;
    }

    public static PendingChange forSchedule(Long jobId, Long sourceItemId, Long scheduleId,
            PendingChangeType changeType, String beforeValue, String afterValue, Instant now) {
        PendingChange change = create(jobId, sourceItemId, changeType, beforeValue, afterValue, now);
        change.targetType = PendingChangeTargetType.SCHEDULE;
        change.scheduleId = scheduleId;
        return change;
    }

    private static PendingChange create(Long jobId, Long sourceItemId, PendingChangeType changeType,
            String beforeValue, String afterValue, Instant now) {
        PendingChange change = new PendingChange();
        change.jobId = jobId;
        change.sourceItemId = sourceItemId;
        change.changeType = changeType;
        change.beforeValue = beforeValue;
        change.afterValue = afterValue;
        change.status = PendingChangeStatus.PENDING;
        change.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        return change;
    }

    public void apply(Instant now) {
        resolve(PendingChangeStatus.APPLIED, now);
    }

    public void discard(Instant now) {
        resolve(PendingChangeStatus.DISCARDED, now);
    }

    private void resolve(PendingChangeStatus newStatus, Instant now) {
        status = newStatus;
        resolvedAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    public boolean isPending() {
        return status == PendingChangeStatus.PENDING;
    }

    /** 대상 체크리스트 항목 또는 일정 ID. */
    public Long getTargetId() {
        return targetType == PendingChangeTargetType.CHECKLIST_ITEM ? checklistItemId : scheduleId;
    }

    public Long getId() {
        return id;
    }

    public Long getJobId() {
        return jobId;
    }

    public Long getSourceItemId() {
        return sourceItemId;
    }

    public PendingChangeTargetType getTargetType() {
        return targetType;
    }

    public PendingChangeType getChangeType() {
        return changeType;
    }

    public String getBeforeValue() {
        return beforeValue;
    }

    public String getAfterValue() {
        return afterValue;
    }

    public PendingChangeStatus getStatus() {
        return status;
    }
}
