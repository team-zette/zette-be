CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(255) NULL,
    name VARCHAR(255) NULL,
    role VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_users_status_created_at (status, created_at)
);

CREATE TABLE analysis_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    failure_code VARCHAR(100) NULL,
    reupload_guide VARCHAR(50) NULL,
    schedules_generated_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    deadline_at TIMESTAMP(6) NOT NULL,
    completed_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_analysis_jobs_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_analysis_jobs_user_created_at (user_id, created_at),
    INDEX idx_analysis_jobs_status_deadline_at (status, deadline_at)
);

CREATE TABLE analysis_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    job_id BIGINT NOT NULL,
    field_type VARCHAR(30) NOT NULL,
    ai_item_id VARCHAR(100) NOT NULL,
    sort_order INT NOT NULL,
    item_status VARCHAR(30) NOT NULL,
    source_value TEXT NULL,
    normalized_value JSON NULL,
    evidence_quote TEXT NULL,
    source_location JSON NOT NULL,
    review_required BOOLEAN NOT NULL,
    review_reasons JSON NOT NULL,
    review_note TEXT NULL,
    edited_value JSON NULL,
    excluded BOOLEAN NOT NULL,
    confirmation_status VARCHAR(30) NOT NULL,
    confirmed_value JSON NULL,
    confirmed_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_analysis_items_job
        FOREIGN KEY (job_id) REFERENCES analysis_jobs (id) ON DELETE CASCADE,
    INDEX idx_analysis_items_job_field_sort (job_id, field_type, sort_order)
);

CREATE TABLE schedules (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    job_id BIGINT NOT NULL,
    source_item_id BIGINT NOT NULL,
    type VARCHAR(20) NOT NULL,
    name VARCHAR(255) NOT NULL,
    start_at TIMESTAMP(6) NULL,
    end_at TIMESTAMP(6) NULL,
    deadline_at TIMESTAMP(6) NULL,
    all_day BOOLEAN NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    deleted_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_schedules_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_schedules_job
        FOREIGN KEY (job_id) REFERENCES analysis_jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_schedules_source_item
        FOREIGN KEY (source_item_id) REFERENCES analysis_items (id) ON DELETE CASCADE,
    CONSTRAINT uk_schedules_source_item UNIQUE (source_item_id),
    INDEX idx_schedules_user_deadline_at (user_id, deadline_at),
    INDEX idx_schedules_user_start_at (user_id, start_at)
);
