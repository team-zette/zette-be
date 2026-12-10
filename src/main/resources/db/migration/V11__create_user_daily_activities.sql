CREATE TABLE user_daily_activities (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    activity_date DATE NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_daily_activities_user_date (user_id, activity_date),
    INDEX idx_user_daily_activities_date_user (activity_date, user_id)
);
