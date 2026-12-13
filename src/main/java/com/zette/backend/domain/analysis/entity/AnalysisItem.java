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
 * 문서에서 추출한 항목. AI 추출값과 사용자가 수정·확정한 값은 따로 보관한다.
 * JSON 칼럼의 키는 camelCase로 저장한다.
 */
@Entity
@Table(name = "analysis_items")
public class AnalysisItem {

    private static final int MAX_TITLE_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false, updatable = false)
    private Long jobId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "field_type", nullable = false, updatable = false, length = 30)
    private AnalysisFieldType fieldType;

    @Column(name = "ai_item_id", nullable = false, updatable = false, length = 100)
    private String aiItemId;

    @Column(name = "sort_order", nullable = false, updatable = false)
    private int sortOrder;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "item_status", nullable = false, updatable = false, length = 30)
    private AnalysisItemStatus itemStatus;

    @Column(name = "source_value", updatable = false, columnDefinition = "TEXT")
    private String sourceValue;

    @Column(name = "title", updatable = false, length = 255)
    private String title;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "normalized_value", updatable = false)
    private String normalizedValue;

    @Column(name = "evidence_quote", updatable = false, columnDefinition = "TEXT")
    private String evidenceQuote;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "source_location", nullable = false, updatable = false)
    private String sourceLocation;

    @Column(name = "review_required", nullable = false, updatable = false)
    private boolean reviewRequired;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "review_reasons", nullable = false, updatable = false)
    private String reviewReasons;

    @Column(name = "review_note", updatable = false, columnDefinition = "TEXT")
    private String reviewNote;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "edited_value")
    private String editedValue;

    @Column(name = "excluded", nullable = false)
    private boolean excluded;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "confirmation_status", nullable = false, length = 30)
    private ConfirmationStatus confirmationStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "confirmed_value")
    private String confirmedValue;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AnalysisItem() {
    }

    /** AI가 추출한 항목을 확정 전 초안으로 만든다. */
    public static AnalysisItem draft(Long jobId, AnalysisFieldType fieldType, int sortOrder, Extracted extracted,
            Instant now) {
        AnalysisItem item = new AnalysisItem();
        item.jobId = jobId;
        item.fieldType = fieldType;
        item.sortOrder = sortOrder;
        item.aiItemId = extracted.aiItemId();
        item.itemStatus = extracted.itemStatus();
        item.sourceValue = extracted.sourceValue();
        item.title = normalizeTitle(extracted.title());
        item.normalizedValue = extracted.normalizedValue();
        item.evidenceQuote = extracted.evidenceQuote();
        item.sourceLocation = extracted.sourceLocation();
        item.reviewRequired = extracted.reviewRequired();
        item.reviewReasons = extracted.reviewReasons();
        item.reviewNote = extracted.reviewNote();
        item.excluded = false;
        item.confirmationStatus = ConfirmationStatus.DRAFT;
        item.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        item.updatedAt = item.createdAt;
        return item;
    }

    /**
     * 사용자의 수정값과 제외 여부를 바꾼다. 확정된 항목이면 다시 확정해야 하는 상태로 바꾸고,
     * 체크리스트·일정은 재확정 전까지 이전 확정값({@code confirmed_value})을 계속 쓴다.
     *
     * @param editedValue {@code { text, normalizedValue }} JSON. null이면 수정 취소
     */
    public void review(String editedValue, boolean excluded, Instant now) {
        this.editedValue = editedValue;
        this.excluded = excluded;
        if (confirmationStatus == ConfirmationStatus.CONFIRMED) {
            confirmationStatus = ConfirmationStatus.NEEDS_RECONFIRM;
        }
        this.updatedAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * 현재 값({@code { text, normalizedValue }})을 확정값으로 저장한다. 체크리스트·일정은 이 값을 쓴다.
     * 제외한 항목은 "제외로 확정"하며 확정값은 {@code null}이다. 이미 확정한 항목이면 아무것도 바꾸지 않는다.
     */
    public void confirm(String confirmedValue, Instant now) {
        if (confirmationStatus == ConfirmationStatus.CONFIRMED) {
            return;
        }
        Instant truncated = now.truncatedTo(ChronoUnit.MICROS);
        this.confirmedValue = confirmedValue;
        this.confirmationStatus = ConfirmationStatus.CONFIRMED;
        this.confirmedAt = truncated;
        this.updatedAt = truncated;
    }

    public Long getId() {
        return id;
    }

    public Long getJobId() {
        return jobId;
    }

    public AnalysisFieldType getFieldType() {
        return fieldType;
    }

    public AnalysisItemStatus getItemStatus() {
        return itemStatus;
    }

    public String getSourceValue() {
        return sourceValue;
    }

    public String getTitle() {
        return title;
    }

    public String getNormalizedValue() {
        return normalizedValue;
    }

    public String getEvidenceQuote() {
        return evidenceQuote;
    }

    public String getSourceLocation() {
        return sourceLocation;
    }

    public boolean isReviewRequired() {
        return reviewRequired;
    }

    public String getReviewReasons() {
        return reviewReasons;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public String getEditedValue() {
        return editedValue;
    }

    public boolean isExcluded() {
        return excluded;
    }

    public ConfirmationStatus getConfirmationStatus() {
        return confirmationStatus;
    }

    public String getConfirmedValue() {
        return confirmedValue;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    /** AI 추출값. JSON 값은 저장할 문자열로 변환된 상태다. */
    public record Extracted(
            String aiItemId,
            AnalysisItemStatus itemStatus,
            String sourceValue,
            String title,
            String normalizedValue,
            String evidenceQuote,
            String sourceLocation,
            boolean reviewRequired,
            String reviewReasons,
            String reviewNote) {
    }

    private static String normalizeTitle(String title) {
        if (title == null || title.isBlank()) {
            return null;
        }
        String stripped = title.strip();
        if (stripped.codePointCount(0, stripped.length()) <= MAX_TITLE_LENGTH) {
            return stripped;
        }
        return stripped.substring(0, stripped.offsetByCodePoints(0, MAX_TITLE_LENGTH));
    }
}
