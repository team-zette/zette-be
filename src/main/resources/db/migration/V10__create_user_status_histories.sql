CREATE TABLE user_status_histories (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    admin_user_id BIGINT NULL,
    previous_status VARCHAR(20) NOT NULL,
    new_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_user_status_histories_user_created_at (user_id, created_at),
    INDEX idx_user_status_histories_admin_created_at (admin_user_id, created_at)
);
