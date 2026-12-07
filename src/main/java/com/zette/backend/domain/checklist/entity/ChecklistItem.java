package com.zette.backend.domain.checklist.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 체크리스트 항목. 확정된 분석 항목 1개로 만들며, 삭제하면 {@code deleted_at}만 기록한다. */
@Entity
@Table(name = "checklist_items")
public class ChecklistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "checklist_id", nullable = false, updatable = false)
    private Long checklistId;

    @Column(name = "source_item_id", nullable = false, updatable = false)
    private Long sourceItemId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "completed", nullable = false)
    private boolean completed;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected ChecklistItem() {
    }

    public static ChecklistItem create(Long checklistId, Long sourceItemId, String name, int sortOrder, Instant now) {
        ChecklistItem item = new ChecklistItem();
        item.checklistId = checklistId;
        item.sourceItemId = sourceItemId;
        item.name = name;
        item.completed = false;
        item.sortOrder = sortOrder;
        item.createdAt = now;
        item.updatedAt = now;
        return item;
    }

    public Long getId() {
        return id;
    }

    public Long getChecklistId() {
        return checklistId;
    }

    public Long getSourceItemId() {
        return sourceItemId;
    }

    public String getName() {
        return name;
    }

    public boolean isCompleted() {
        return completed;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
