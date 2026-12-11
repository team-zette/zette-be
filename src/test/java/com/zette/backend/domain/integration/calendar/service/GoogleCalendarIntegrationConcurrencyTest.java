package com.zette.backend.domain.integration.calendar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.integration.calendar.CalendarExportAction;
import com.zette.backend.domain.integration.calendar.GoogleCalendarClient;
import com.zette.backend.domain.integration.calendar.GoogleCalendarTokenCipher;
import com.zette.backend.domain.integration.calendar.service.GoogleCalendarIntegrationService.ExportOutcome;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ActiveProfiles("local")
@SpringBootTest
@TestPropertySource(properties =
        "zette.google-calendar.token-encryption-key=MDEyMzQ1Njc4OUFCQ0RFRjAxMjM0NTY3ODlBQkNERUY=")
class GoogleCalendarIntegrationConcurrencyTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GoogleCalendarIntegrationService integrationService;

    @Autowired
    private GoogleCalendarTokenCipher tokenCipher;

    @MockitoBean
    private GoogleCalendarClient calendarClient;

    private long userId;

    @AfterEach
    void cleanUp() {
        if (userId != 0) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    void concurrentFirstCreateCreatesOnlyOneGoogleEvent() throws Exception {
        long scheduleId = insertSchedule("Concurrent document title");
        insertConnection();

        CountDownLatch createStarted = new CountDownLatch(1);
        CountDownLatch allowCreateToFinish = new CountDownLatch(1);
        AtomicInteger createCount = new AtomicInteger();
        when(calendarClient.createEvent(anyString(), eq("primary"), anyMap())).thenAnswer(invocation -> {
            createCount.incrementAndGet();
            createStarted.countDown();
            assertThat(allowCreateToFinish.await(5, TimeUnit.SECONDS)).isTrue();
            return "google-event-1";
        });
        when(calendarClient.verifyEvent(anyString(), eq("primary"), anyString())).thenReturn(true);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ExportOutcome> first = executor.submit(
                    () -> integrationService.export(userId, scheduleId, CalendarExportAction.CREATE));
            assertThat(createStarted.await(5, TimeUnit.SECONDS)).isTrue();
            Future<ExportOutcome> second = executor.submit(
                    () -> integrationService.export(userId, scheduleId, CalendarExportAction.CREATE));

            // 잠금이 없으면 두 번째 요청도 createEvent까지 들어오는지 확인한 뒤 첫 요청을 끝낸다.
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            while (createCount.get() < 2 && System.nanoTime() < until) {
                Thread.sleep(20);
            }
            allowCreateToFinish.countDown();

            assertThat(first.get(10, TimeUnit.SECONDS).created()).isTrue();
            assertThat(second.get(10, TimeUnit.SECONDS).created()).isFalse();
        } finally {
            executor.shutdownNow();
        }

        assertThat(createCount).hasValue(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM external_calendar_events WHERE schedule_id = ? AND provider = 'GOOGLE'",
                Integer.class,
                scheduleId)).isEqualTo(1);
    }

    @Test
    void usesAnalysisJobTitleAsGoogleEventSummary() {
        long scheduleId = insertSchedule("Concurrent document title");
        insertConnection();
        when(calendarClient.createEvent(anyString(), eq("primary"), anyMap())).thenReturn("google-event-title");

        integrationService.export(userId, scheduleId, CalendarExportAction.CREATE);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> eventCaptor = ArgumentCaptor.forClass(Map.class);
        verify(calendarClient).createEvent(anyString(), eq("primary"), eventCaptor.capture());
        assertThat(eventCaptor.getValue()).containsEntry("summary", "Concurrent document title");
    }

    @Test
    void usesFileNameWhenAnalysisJobHasNoTitle() {
        long scheduleId = insertSchedule(null);
        insertConnection();
        when(calendarClient.createEvent(anyString(), eq("primary"), anyMap())).thenReturn("google-event-file-name");

        integrationService.export(userId, scheduleId, CalendarExportAction.CREATE);

        ArgumentCaptor<Map<String, Object>> eventCaptor = ArgumentCaptor.forClass(Map.class);
        verify(calendarClient).createEvent(anyString(), eq("primary"), eventCaptor.capture());
        assertThat(eventCaptor.getValue()).containsEntry("summary", "concurrent.pdf");
    }

    @Test
    void usesAnalysisJobTitleWhenUpdatingExistingGoogleEvent() {
        long scheduleId = insertSchedule("Concurrent document title");
        insertConnection();
        when(calendarClient.createEvent(anyString(), eq("primary"), anyMap())).thenReturn("google-event-update");

        integrationService.export(userId, scheduleId, CalendarExportAction.CREATE);
        integrationService.export(userId, scheduleId, CalendarExportAction.UPDATE);

        ArgumentCaptor<Map<String, Object>> eventCaptor = ArgumentCaptor.forClass(Map.class);
        verify(calendarClient).updateEvent(anyString(), eq("primary"), eq("google-event-update"), eventCaptor.capture());
        assertThat(eventCaptor.getValue()).containsEntry("summary", "Concurrent document title");
    }

    private long insertSchedule(String documentTitle) {
        jdbcTemplate.update(
                "INSERT INTO users (role, status, created_at, updated_at) VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))");
        userId = lastId();
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs
                    (user_id, file_name, file_type, status, title, created_at, deadline_at, completed_at)
                VALUES (?, 'concurrent.pdf', 'PDF', 'SUCCEEDED', ?, CURRENT_TIMESTAMP(6),
                        CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE, CURRENT_TIMESTAMP(6))
                """,
                userId,
                documentTitle);
        long jobId = lastId();
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items
                    (job_id, field_type, ai_item_id, sort_order, item_status, source_value, source_location,
                     review_required, review_reasons, excluded, confirmation_status, confirmed_value,
                     confirmed_at, created_at, updated_at)
                VALUES (?, 'FINAL_DEADLINE', 'AI-CONCURRENT', 1, 'PRESENT', 'deadline', JSON_OBJECT('locatorType', 'pdf_text'),
                        FALSE, JSON_ARRAY(), FALSE, 'CONFIRMED',
                        JSON_OBJECT('text', 'Concurrent create test', 'normalizedValue',
                            JSON_OBJECT('dateType', 'exact_datetime', 'startIso', '2026-12-31T18:00:00+09:00')),
                        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId);
        long sourceItemId = lastId();
        jdbcTemplate.update(
                """
                INSERT INTO schedules
                    (user_id, job_id, source_item_id, type, name, deadline_at, all_day, created_at, updated_at)
                VALUES (?, ?, ?, 'DEADLINE', 'Concurrent create test', '2026-12-31 18:00:00', FALSE,
                        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                userId,
                jobId,
                sourceItemId);
        return lastId();
    }

    private void insertConnection() {
        jdbcTemplate.update(
                """
                INSERT INTO external_calendar_connections
                    (user_id, provider, calendar_id, access_token, refresh_token, access_token_expires_at,
                     status, connected_at, updated_at)
                VALUES (?, 'GOOGLE', 'primary', ?, NULL, ?, 'CONNECTED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                userId,
                tokenCipher.encrypt("access-token"),
                java.sql.Timestamp.from(Instant.now().plusSeconds(3600)));
    }

    private long lastId() {
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
