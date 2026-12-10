package com.zette.backend.domain.integration.calendar.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CalendarConnectionStatusUpdater {

    private static final String PROVIDER = "GOOGLE";

    private final JdbcTemplate jdbcTemplate;

    public CalendarConnectionStatusUpdater(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markReauthRequired(long userId) {
        jdbcTemplate.update(
                "UPDATE external_calendar_connections SET status = 'REAUTH_REQUIRED', updated_at = CURRENT_TIMESTAMP(6) WHERE user_id = ? AND provider = ?",
                userId,
                PROVIDER);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveRefreshedAccessToken(long connectionId, String encryptedAccessToken, java.sql.Timestamp expiresAt) {
        jdbcTemplate.update(
                "UPDATE external_calendar_connections SET access_token = ?, access_token_expires_at = ?, status = 'CONNECTED', updated_at = CURRENT_TIMESTAMP(6) WHERE id = ?",
                encryptedAccessToken,
                expiresAt,
                connectionId);
    }
}
