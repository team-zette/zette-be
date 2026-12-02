CREATE TABLE analysis_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    job_id BIGINT NOT NULL,
    attempt_no INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    result_schema_version VARCHAR(20) NOT NULL,
    ai_error_code VARCHAR(100) NULL,
    integration_error_code VARCHAR(100) NULL,
    retryable BOOLEAN NULL,
    requires_reupload BOOLEAN NULL,
    failed_stage VARCHAR(50) NULL,
    analysis_version VARCHAR(50) NULL,
    gemini_model_id VARCHAR(100) NULL,
    preprocessing_version VARCHAR(50) NULL,
    input_tokens INT NULL,
    stage_durations JSON NULL,
    total_duration_ms BIGINT NULL,
    started_at TIMESTAMP(6) NOT NULL,
    finished_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_analysis_attempts_job
        FOREIGN KEY (job_id) REFERENCES analysis_jobs (id) ON DELETE CASCADE,
    CONSTRAINT uk_analysis_attempts_job_attempt_no UNIQUE (job_id, attempt_no)
);

CREATE TABLE checklists (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    job_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_checklists_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_checklists_job
        FOREIGN KEY (job_id) REFERENCES analysis_jobs (id) ON DELETE CASCADE,
    CONSTRAINT uk_checklists_job UNIQUE (job_id),
    INDEX idx_checklists_user_created_at (user_id, created_at)
);

CREATE TABLE checklist_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    checklist_id BIGINT NOT NULL,
    source_item_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    completed BOOLEAN NOT NULL,
    sort_order INT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    deleted_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_checklist_items_checklist
        FOREIGN KEY (checklist_id) REFERENCES checklists (id) ON DELETE CASCADE,
    CONSTRAINT fk_checklist_items_source_item
        FOREIGN KEY (source_item_id) REFERENCES analysis_items (id) ON DELETE CASCADE,
    CONSTRAINT uk_checklist_items_source_item UNIQUE (source_item_id)
);

CREATE TABLE pending_changes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    job_id BIGINT NOT NULL,
    source_item_id BIGINT NOT NULL,
    checklist_item_id BIGINT NULL,
    schedule_id BIGINT NULL,
    target_type VARCHAR(20) NOT NULL,
    change_type VARCHAR(20) NOT NULL,
    before_value JSON NULL,
    after_value JSON NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    resolved_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_pending_changes_job
        FOREIGN KEY (job_id) REFERENCES analysis_jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_pending_changes_source_item
        FOREIGN KEY (source_item_id) REFERENCES analysis_items (id) ON DELETE CASCADE,
    CONSTRAINT fk_pending_changes_checklist_item
        FOREIGN KEY (checklist_item_id) REFERENCES checklist_items (id) ON DELETE CASCADE,
    CONSTRAINT fk_pending_changes_schedule
        FOREIGN KEY (schedule_id) REFERENCES schedules (id) ON DELETE CASCADE
);

CREATE TABLE analysis_stats (
    id BIGINT NOT NULL AUTO_INCREMENT,
    file_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    completed_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_analysis_stats_created_at_file_type (created_at, file_type)
);
