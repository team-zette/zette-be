CREATE TABLE external_calendar_connections (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    calendar_id VARCHAR(255) NOT NULL,
    access_token TEXT NOT NULL,
    refresh_token TEXT NULL,
    access_token_expires_at TIMESTAMP(6) NULL,
    status VARCHAR(30) NOT NULL,
    connected_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_external_calendar_connections_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uk_external_calendar_connections_user_provider UNIQUE (user_id, provider),
    INDEX idx_external_calendar_connections_status (status)
);

CREATE TABLE external_calendar_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    connection_id BIGINT NOT NULL,
    schedule_id BIGINT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    external_event_id VARCHAR(255) NOT NULL,
    synced_at TIMESTAMP(6) NOT NULL,
    last_result VARCHAR(30) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_external_calendar_events_connection
        FOREIGN KEY (connection_id) REFERENCES external_calendar_connections (id) ON DELETE CASCADE,
    CONSTRAINT fk_external_calendar_events_schedule
        FOREIGN KEY (schedule_id) REFERENCES schedules (id) ON DELETE CASCADE,
    CONSTRAINT uk_external_calendar_events_schedule_provider UNIQUE (schedule_id, provider),
    INDEX idx_external_calendar_events_connection (connection_id)
);
