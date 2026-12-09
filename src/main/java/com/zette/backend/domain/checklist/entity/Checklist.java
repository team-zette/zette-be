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

/** 분석 작업 1개당 1개인 체크리스트. */
@Entity
@Table(name = "checklists")
public class Checklist {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "job_id", nullable = false, updatable = false)
    private Long jobId;

    /** 만들 때의 파일명. API 응답의 제목·파일명은 분석 작업({@code analysis_jobs})에서 읽는다. */
    @Column(name = "title", nullable = false)
    private String title;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Checklist() {
    }

    public static Checklist create(Long userId, Long jobId, String title, Instant now) {
        Checklist checklist = new Checklist();
        checklist.userId = userId;
        checklist.jobId = jobId;
        checklist.title = title;
        checklist.createdAt = now;
        return checklist;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getJobId() {
        return jobId;
    }

    public String getTitle() {
        return title;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
