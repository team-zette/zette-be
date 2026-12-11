package com.zette.backend.domain.integration.calendar.service;

import com.zette.backend.domain.integration.calendar.CalendarConnectionStatus;
import com.zette.backend.domain.integration.calendar.CalendarExportAction;
import com.zette.backend.domain.integration.calendar.CalendarExportResult;
import com.zette.backend.domain.integration.calendar.CalendarIntegrationErrorCode;
import com.zette.backend.domain.integration.calendar.GoogleCalendarClient;
import com.zette.backend.domain.integration.calendar.GoogleCalendarTokenCipher;
import com.zette.backend.domain.integration.calendar.dto.CalendarConnectionResponse;
import com.zette.backend.domain.integration.calendar.dto.CalendarExportResponse;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.security.SessionSecurityConstants;
import jakarta.servlet.http.HttpSession;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class GoogleCalendarIntegrationService {

    private static final Logger log = LoggerFactory.getLogger(GoogleCalendarIntegrationService.class);
    private static final String PROVIDER = "GOOGLE";
    private static final String STATE_SESSION_KEY = "zette.google-calendar.oauth-state";
    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter GOOGLE_DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private final JdbcTemplate jdbcTemplate;
    private final GoogleCalendarClient calendarClient;
    private final GoogleCalendarTokenCipher tokenCipher;
    private final CalendarConnectionStatusUpdater connectionStatusUpdater;
    private final JsonMapper jsonMapper;
    private final String clientId;
    private final String redirectUri;
    private final String frontendUrl;

    public GoogleCalendarIntegrationService(
            JdbcTemplate jdbcTemplate,
            GoogleCalendarClient calendarClient,
            GoogleCalendarTokenCipher tokenCipher,
            CalendarConnectionStatusUpdater connectionStatusUpdater,
            JsonMapper jsonMapper,
            @Value("${spring.security.oauth2.client.registration.google.client-id:}") String clientId,
            @Value("${zette.google-calendar.redirect-uri:http://localhost:8080/api/integrations/google-calendar/callback}") String redirectUri,
            @Value("${zette.frontend.url:http://localhost:5173}") String frontendUrl) {
        this.jdbcTemplate = jdbcTemplate;
        this.calendarClient = calendarClient;
        this.tokenCipher = tokenCipher;
        this.connectionStatusUpdater = connectionStatusUpdater;
        this.jsonMapper = jsonMapper;
        this.clientId = clientId;
        this.redirectUri = redirectUri;
        this.frontendUrl = frontendUrl;
    }

    public CalendarConnectionResponse getConnection(long userId) {
        try {
            Connection connection = findConnection(userId);
            CalendarConnectionStatus status = CalendarConnectionStatus.valueOf(connection.status());
            return new CalendarConnectionResponse(
                    "google",
                    status,
                    connection.connectedAt(),
                    status == CalendarConnectionStatus.REAUTH_REQUIRED);
        } catch (EmptyResultDataAccessException exception) {
            return new CalendarConnectionResponse("google", CalendarConnectionStatus.DISCONNECTED, null, false);
        }
    }

    public String beginAuthorization(long userId, HttpSession session) {
        if (clientId == null || clientId.isBlank()) {
            throw new BusinessException(CalendarIntegrationErrorCode.INTEGRATION_UNAVAILABLE);
        }
        String state = UUID.randomUUID().toString();
        session.setAttribute(STATE_SESSION_KEY, state);
        return "https://accounts.google.com/o/oauth2/v2/auth?client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&response_type=code"
                + "&scope=" + encode("https://www.googleapis.com/auth/calendar.events")
                + "&access_type=offline"
                + "&prompt=consent"
                + "&include_granted_scopes=true"
                + "&state=" + encode(state);
    }

    @Transactional
    public void completeAuthorization(HttpSession session, String code, String state) {
        Object expectedState = session.getAttribute(STATE_SESSION_KEY);
        session.removeAttribute(STATE_SESSION_KEY);
        if (expectedState == null || state == null || !state.equals(expectedState)) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST, "Google Calendar 연결 상태가 유효하지 않습니다.");
        }
        Object userIdValue = session.getAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE);
        if (!(userIdValue instanceof Number userIdValueAsNumber) || code == null || code.isBlank()) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
        long userId = userIdValueAsNumber.longValue();
        try {
            GoogleCalendarClient.TokenResponse token = calendarClient.exchangeCode(code, redirectUri);
            Instant now = Instant.now();
            String encryptedRefreshToken = token.refreshToken() == null ? existingRefreshToken(userId) : tokenCipher.encrypt(token.refreshToken());
            jdbcTemplate.update(
                    """
                    INSERT INTO external_calendar_connections
                        (user_id, provider, calendar_id, access_token, refresh_token, access_token_expires_at,
                         status, connected_at, updated_at)
                    VALUES (?, ?, 'primary', ?, ?, ?, 'CONNECTED', ?, ?)
                    ON DUPLICATE KEY UPDATE
                        calendar_id = 'primary', access_token = VALUES(access_token),
                        refresh_token = COALESCE(VALUES(refresh_token), refresh_token),
                        access_token_expires_at = VALUES(access_token_expires_at),
                        status = 'CONNECTED', updated_at = VALUES(updated_at)
                    """,
                    userId,
                    PROVIDER,
                    tokenCipher.encrypt(token.accessToken()),
                    encryptedRefreshToken,
                    Timestamp.from(now.plus(token.expiresIn())),
                    Timestamp.from(now),
                    Timestamp.from(now));
        } catch (RestClientResponseException exception) {
            logGoogleApiError("exchange authorization code", exception);
            throw new BusinessException(CalendarIntegrationErrorCode.EXTERNAL_SERVICE_ERROR);
        }
    }

    @Transactional
    public void disconnect(long userId) {
        jdbcTemplate.update(
                """
                UPDATE external_calendar_connections
                SET status = 'DISCONNECTED', access_token = NULL, refresh_token = NULL,
                    access_token_expires_at = NULL, updated_at = CURRENT_TIMESTAMP(6)
                WHERE user_id = ? AND provider = ?
                """,
                userId,
                PROVIDER);
    }

    public String frontendIntegrationResultUrl(boolean connected) {
        return frontendIntegrationResultUrl(connected, null);
    }

    public String frontendIntegrationResultUrl(boolean connected, String errorCode) {
        String result = frontendUrl + "/settings/integrations?result=" + (connected ? "connected" : "failed");
        return errorCode == null ? result : result + "&code=" + encode(errorCode);
    }

    public void cancelAuthorization(HttpSession session) {
        session.removeAttribute(STATE_SESSION_KEY);
    }

    @Transactional
    public ExportOutcome export(long userId, long scheduleId, CalendarExportAction action) {
        Schedule schedule = findSchedule(userId, scheduleId);
        Connection connection = findConnectionOrThrow(userId);
        if (connection.status().equals(CalendarConnectionStatus.DISCONNECTED.name())) {
            throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
        }
        Connection usableConnection = refreshIfNeeded(connection);
        EventMapping mapping = findEventMapping(scheduleId);
        if (action == CalendarExportAction.CREATE && mapping != null) {
            try {
                boolean eventExists = calendarClient.verifyEvent(
                        tokenCipher.decrypt(usableConnection.accessToken()), usableConnection.calendarId(), mapping.externalEventId());
                if (eventExists) {
                    return new ExportOutcome(false, toResponse(scheduleId, mapping.externalEventId(), mapping.syncedAt()));
                }
                deleteEventMapping(scheduleId);
                mapping = null;
            } catch (RestClientResponseException exception) {
                logGoogleApiError("verify event", exception);
                if (isMissingExternalEvent(exception)) {
                    deleteEventMapping(scheduleId);
                    mapping = null;
                } else if (exception.getStatusCode().value() == 401) {
                    connectionStatusUpdater.markReauthRequired(userId);
                    throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
                } else {
                    throw new BusinessException(CalendarIntegrationErrorCode.EXTERNAL_SERVICE_ERROR);
                }
            }
        }
        if (action == CalendarExportAction.UPDATE && mapping == null) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "등록된 Google Calendar 이벤트를 찾을 수 없습니다.");
        }

        Map<String, Object> event = toGoogleEvent(schedule);
        String accessToken = tokenCipher.decrypt(usableConnection.accessToken());
        try {
            String eventId = mapping == null
                    ? calendarClient.createEvent(accessToken, usableConnection.calendarId(), event)
                    : mapping.externalEventId();
            if (mapping != null) {
                calendarClient.updateEvent(accessToken, usableConnection.calendarId(), eventId, event);
            }
            Instant syncedAt = Instant.now();
            if (mapping == null) {
                insertEventMapping(usableConnection.id(), scheduleId, eventId, syncedAt);
            } else {
                jdbcTemplate.update(
                        "UPDATE external_calendar_events SET connection_id = ?, synced_at = ?, last_result = ? WHERE schedule_id = ? AND provider = ?",
                        usableConnection.id(), Timestamp.from(syncedAt), CalendarExportResult.SUCCEEDED.name(), scheduleId, PROVIDER);
            }
            return new ExportOutcome(mapping == null, toResponse(scheduleId, eventId, syncedAt));
        } catch (RestClientResponseException exception) {
            logGoogleApiError(mapping == null ? "create event" : "update event", exception);
            if (exception.getStatusCode().value() == 401) {
                connectionStatusUpdater.markReauthRequired(userId);
                throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
            }
            if (mapping != null && isMissingExternalEvent(exception)) {
                deleteEventMapping(scheduleId);
                try {
                    String recreatedEventId = calendarClient.createEvent(accessToken, usableConnection.calendarId(), event);
                    Instant syncedAt = Instant.now();
                    insertEventMapping(usableConnection.id(), scheduleId, recreatedEventId, syncedAt);
                    return new ExportOutcome(true, toResponse(scheduleId, recreatedEventId, syncedAt));
                } catch (RestClientResponseException recreateException) {
                    logGoogleApiError("recreate event", recreateException);
                    if (recreateException.getStatusCode().value() == 401) {
                        connectionStatusUpdater.markReauthRequired(userId);
                        throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
                    }
                    throw new BusinessException(CalendarIntegrationErrorCode.EXTERNAL_SERVICE_ERROR);
                }
            }
            throw new BusinessException(CalendarIntegrationErrorCode.EXTERNAL_SERVICE_ERROR);
        }
    }

    private Connection refreshIfNeeded(Connection connection) {
        if (connection.status().equals(CalendarConnectionStatus.REAUTH_REQUIRED.name())) {
            throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
        }
        if (connection.accessTokenExpiresAt() != null && connection.accessTokenExpiresAt().isAfter(Instant.now().plus(60, ChronoUnit.SECONDS))) {
            return connection;
        }
        if (connection.refreshToken() == null) {
            connectionStatusUpdater.markReauthRequired(connection.userId());
            throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
        }
        try {
            GoogleCalendarClient.TokenResponse token = calendarClient.refreshAccessToken(tokenCipher.decrypt(connection.refreshToken()));
            Instant expiresAt = Instant.now().plus(token.expiresIn());
            String encryptedAccessToken = tokenCipher.encrypt(token.accessToken());
            connectionStatusUpdater.saveRefreshedAccessToken(
                    connection.id(), encryptedAccessToken, Timestamp.from(expiresAt));
            return new Connection(
                    connection.id(), connection.userId(), connection.calendarId(), encryptedAccessToken,
                    connection.refreshToken(), expiresAt, CalendarConnectionStatus.CONNECTED.name(), connection.connectedAt());
        } catch (RestClientResponseException exception) {
            logGoogleApiError("refresh access token", exception);
            connectionStatusUpdater.markReauthRequired(connection.userId());
            throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
        }
    }

    private String existingRefreshToken(long userId) {
        try {
            return findConnection(userId).refreshToken();
        } catch (EmptyResultDataAccessException exception) {
            return null;
        }
    }

    private Connection findConnectionOrThrow(long userId) {
        try {
            return findConnection(userId);
        } catch (EmptyResultDataAccessException exception) {
            throw new BusinessException(CalendarIntegrationErrorCode.REAUTH_REQUIRED);
        }
    }

    private Connection findConnection(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT id, user_id, calendar_id, access_token, refresh_token, access_token_expires_at, status, connected_at FROM external_calendar_connections WHERE user_id = ? AND provider = ?",
                (resultSet, rowNum) -> new Connection(
                        resultSet.getLong("id"), resultSet.getLong("user_id"), resultSet.getString("calendar_id"),
                        resultSet.getString("access_token"), resultSet.getString("refresh_token"),
                        timestamp(resultSet.getTimestamp("access_token_expires_at")), resultSet.getString("status"),
                        timestamp(resultSet.getTimestamp("connected_at"))),
                userId,
                PROVIDER);
    }

    private Schedule findSchedule(long userId, long scheduleId) {
        try {
            return jdbcTemplate.queryForObject(
                    """
                    SELECT s.id, s.name, s.start_at, s.end_at, s.deadline_at, s.all_day,
                           COALESCE(NULLIF(j.title, ''), NULLIF(j.file_name, ''), s.name) AS document_title
                    FROM schedules s
                    JOIN analysis_jobs j ON j.id = s.job_id
                    WHERE s.id = ? AND s.user_id = ? AND s.deleted_at IS NULL
                    FOR UPDATE OF s
                    """,
                    (resultSet, rowNum) -> new Schedule(
                            resultSet.getLong("id"), resultSet.getString("name"),
                            timestamp(resultSet.getTimestamp("start_at")), timestamp(resultSet.getTimestamp("end_at")),
                            timestamp(resultSet.getTimestamp("deadline_at")), resultSet.getBoolean("all_day"),
                            resultSet.getString("document_title")),
                    scheduleId,
                    userId);
        } catch (EmptyResultDataAccessException exception) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "일정을 찾을 수 없습니다.");
        }
    }

    private EventMapping findEventMapping(long scheduleId) {
        List<EventMapping> mappings = jdbcTemplate.query(
                "SELECT external_event_id, synced_at FROM external_calendar_events WHERE schedule_id = ? AND provider = ? FOR UPDATE",
                (resultSet, rowNum) -> new EventMapping(resultSet.getString("external_event_id"), timestamp(resultSet.getTimestamp("synced_at"))),
                scheduleId,
                PROVIDER);
        return mappings.isEmpty() ? null : mappings.getFirst();
    }

    private Map<String, Object> toGoogleEvent(Schedule schedule) {
        Instant start = schedule.startAt() != null ? schedule.startAt() : schedule.deadlineAt();
        if (start == null) {
            throw new BusinessException(CalendarIntegrationErrorCode.NO_FIXED_DATE);
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("summary", schedule.documentTitle());
        if (schedule.allDay()) {
            LocalDate startDate = start.atZone(SERVICE_ZONE).toLocalDate();
            LocalDate endDate = (schedule.endAt() == null ? start : schedule.endAt()).atZone(SERVICE_ZONE).toLocalDate().plusDays(1);
            event.put("start", Map.of("date", startDate.toString()));
            event.put("end", Map.of("date", endDate.toString()));
        } else {
            Instant end = schedule.endAt() != null ? schedule.endAt() : start.plus(30, ChronoUnit.MINUTES);
            event.put("start", Map.of("dateTime", formatGoogleDateTime(start), "timeZone", SERVICE_ZONE.getId()));
            event.put("end", Map.of("dateTime", formatGoogleDateTime(end), "timeZone", SERVICE_ZONE.getId()));
        }
        return event;
    }

    static String formatGoogleDateTime(Instant value) {
        return value.atZone(SERVICE_ZONE).toOffsetDateTime().format(GOOGLE_DATE_TIME_FORMAT);
    }

    private void logGoogleApiError(String operation, RestClientResponseException exception) {
        String reason = extractGoogleApiReason(jsonMapper, exception.getResponseBodyAsString());
        log.warn("Google Calendar API error. operation={} status={} statusText={} reason={}",
                operation, exception.getStatusCode().value(), exception.getStatusText(), reason);
    }

    static String extractGoogleApiReason(JsonMapper jsonMapper, String responseBody) {
        try {
            JsonNode error = jsonMapper.readTree(responseBody).path("error");
            if (error.isString()) {
                return error.asText();
            }
            JsonNode errors = error.path("errors");
            if (errors.isArray() && !errors.isEmpty()) {
                return errors.get(0).path("reason").asText(null);
            }
        } catch (JacksonException ignored) {
            // The response body may not be JSON; status information is still useful.
        }
        return null;
    }

    private CalendarExportResponse toResponse(long scheduleId, String eventId, Instant syncedAt) {
        return new CalendarExportResponse(scheduleId, "google", CalendarExportResult.SUCCEEDED.name(), eventId, syncedAt);
    }

    private void insertEventMapping(long connectionId, long scheduleId, String eventId, Instant syncedAt) {
        jdbcTemplate.update(
                "INSERT INTO external_calendar_events (connection_id, schedule_id, provider, external_event_id, synced_at, last_result) VALUES (?, ?, ?, ?, ?, ?)",
                connectionId, scheduleId, PROVIDER, eventId, Timestamp.from(syncedAt), CalendarExportResult.SUCCEEDED.name());
    }

    private void deleteEventMapping(long scheduleId) {
        jdbcTemplate.update(
                "DELETE FROM external_calendar_events WHERE schedule_id = ? AND provider = ?",
                scheduleId,
                PROVIDER);
    }

    private static boolean isMissingExternalEvent(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        return status == 404 || status == 410;
    }

    private static Instant timestamp(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public record ExportOutcome(boolean created, CalendarExportResponse response) {
    }

    private record Connection(long id, long userId, String calendarId, String accessToken, String refreshToken,
                              Instant accessTokenExpiresAt, String status, Instant connectedAt) {
    }

    private record EventMapping(String externalEventId, Instant syncedAt) {
    }

    private record Schedule(
            long id,
            String name,
            Instant startAt,
            Instant endAt,
            Instant deadlineAt,
            boolean allDay,
            String documentTitle) {
    }
}
