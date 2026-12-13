package com.zette.backend.domain.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.schedule.dto.response.ScheduleResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 반영 대기 변경용 메서드. 로컬 MySQL로 실행하며, 만든 데이터는 테스트가 끝나면 롤백된다. */
@ActiveProfiles("local")
@SpringBootTest
@Transactional
class ScheduleServiceSyncTest {

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long userId;
    private long jobId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                """
                INSERT INTO users (role, status, created_at, updated_at)
                VALUES ('USER', 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        userId = lastId();
        jdbcTemplate.update(
                """
                INSERT INTO analysis_jobs (user_id, file_name, file_type, status, created_at, deadline_at, completed_at)
                VALUES (?, 'notice.pdf', 'PDF', 'SUCCEEDED', CURRENT_TIMESTAMP(6),
                        CURRENT_TIMESTAMP(6) + INTERVAL 3 MINUTE, CURRENT_TIMESTAMP(6))
                """,
                userId);
        jobId = lastId();
    }

    @Test
    void previewUsesCreationRules() {
        assertThat(preview("FINAL_DEADLINE", "마감", "서류 제출 마감", "exact_date", "2026-11-10", "2026-11-10"))
                .contains(new ScheduleSyncValue("DEADLINE", "서류 제출 마감", null, null, "2026-11-10"));
        assertThat(preview("FINAL_DEADLINE", "마감", " ", "exact_datetime", "2026-11-12T18:00:00+09:00", null))
                .contains(new ScheduleSyncValue("DEADLINE", "마감", null, null, "2026-11-12T18:00+09:00"));
        assertThat(preview("PERIOD", "접수", "접수 기간", "date_range", "2026-11-01", "2026-11-10"))
                .contains(new ScheduleSyncValue("PERIOD", "접수 기간", "2026-11-01", "2026-11-10", null));
    }

    @Test
    void previewPrefersAiTitleOverConfirmedText() {
        assertThat(scheduleService.previewFromConfirmedValue(
                        "PERIOD", "신청 기간", "2026년 12월 10일 ~ 12월 20일", "2026년 12월 10일 ~ 12월 20일",
                        "date_range", "2026-12-10", "2026-12-20"))
                .contains(new ScheduleSyncValue("PERIOD", "신청 기간", "2026-12-10", "2026-12-20", null));
    }

    @Test
    void previewUsesEditedTextBeforeAiTitle() {
        assertThat(scheduleService.previewFromConfirmedValue(
                        "PERIOD", "신청 기간", "원문 기간", "수정한 기간", "date_range", "2026-12-10",
                        "2026-12-20"))
                .contains(new ScheduleSyncValue("PERIOD", "수정한 기간", "2026-12-10", "2026-12-20", null));
    }

    @Test
    void previewIsEmptyWithoutFixedDate() {
        assertThat(preview("FINAL_DEADLINE", "마감", "추후 공지", "unknown", null, null)).isEmpty();
        assertThat(preview("FINAL_DEADLINE", "마감", "마감", "exact_date", null, null)).isEmpty();
        assertThat(preview("REQUIRED_DOCUMENT", "등본", "등본", "exact_date", "2026-11-10", null)).isEmpty();
    }

    /** 날짜만 있는 값과 시각이 섞인 기간도 저장 후 읽은 값과 같은 모양이어야 비교할 수 있다. */
    @Test
    void previewMatchesCreatedSchedule() {
        long deadline =
                insertConfirmedItem("FINAL_DEADLINE", "마감", "exact_datetime", "2026-11-12T18:00:00+09:00", null);
        long period = insertConfirmedItem("PERIOD", "접수 기간", "date_range", "2026-11-01", "2026-11-10T18:00:00+09:00");
        scheduleService.createSchedules(userId, jobId);

        assertThat(scheduleService.findLinkedScheduleForUpdate(deadline).orElseThrow().value())
                .isEqualTo(preview("FINAL_DEADLINE", "마감", "마감", "exact_datetime", "2026-11-12T18:00:00+09:00",
                        null).orElseThrow());
        assertThat(scheduleService.findLinkedScheduleForUpdate(period).orElseThrow().value())
                .isEqualTo(preview("PERIOD", "접수 기간", "접수 기간", "date_range", "2026-11-01",
                        "2026-11-10T18:00:00+09:00").orElseThrow())
                .extracting(ScheduleSyncValue::startDate)
                .isEqualTo("2026-11-01T00:00+09:00");
    }

    @Test
    void scheduleListIncludesGoogleCalendarSyncStatus() {
        long itemId = insertConfirmedItem("FINAL_DEADLINE", "마감", "exact_date", "2026-11-10", null);
        scheduleService.createSchedules(userId, jobId);
        long scheduleId = scheduleService.findLinkedScheduleForUpdate(itemId).orElseThrow().scheduleId();

        jdbcTemplate.update(
                """
                INSERT INTO external_calendar_connections
                    (user_id, provider, calendar_id, access_token, refresh_token, access_token_expires_at,
                     status, connected_at, updated_at)
                VALUES (?, 'GOOGLE', 'primary', 'encrypted-access-token', NULL, NULL,
                        'CONNECTED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                userId);
        long connectionId = lastId();
        jdbcTemplate.update(
                """
                INSERT INTO external_calendar_events
                    (connection_id, schedule_id, provider, external_event_id, synced_at, last_result)
                VALUES (?, ?, 'GOOGLE', 'google-event-1', CURRENT_TIMESTAMP(6), 'SUCCEEDED')
                """,
                connectionId,
                scheduleId);

        ScheduleResponse schedule = scheduleService.getSchedules(userId, null, null).getFirst();
        assertThat(schedule.googleCalendar().registered()).isTrue();
        assertThat(schedule.googleCalendar().status()).isEqualTo("SUCCEEDED");
        assertThat(schedule.googleCalendar().syncedAt()).isNotNull();
    }

    @Test
    void overwriteReplacesNameAndDates() {
        long itemId = insertConfirmedItem("FINAL_DEADLINE", "마감", "exact_date", "2026-11-10", null);
        scheduleService.createSchedules(userId, jobId);
        long scheduleId = scheduleService.findLinkedScheduleForUpdate(itemId).orElseThrow().scheduleId();

        ScheduleSyncValue timed = new ScheduleSyncValue("DEADLINE", "새 마감", null, null, "2026-11-12T18:00+09:00");
        scheduleService.overwriteForSync(scheduleId, timed);
        assertThat(scheduleService.findActiveScheduleForUpdate(scheduleId)).contains(timed);

        ScheduleSyncValue allDay = new ScheduleSyncValue("DEADLINE", "새 마감", null, null, "2026-11-13");
        scheduleService.overwriteForSync(scheduleId, allDay);
        assertThat(scheduleService.findActiveScheduleForUpdate(scheduleId)).contains(allDay);
    }

    @Test
    void deletedScheduleIsNoLongerActive() {
        long itemId = insertConfirmedItem("FINAL_DEADLINE", "마감", "exact_date", "2026-11-10", null);
        scheduleService.createSchedules(userId, jobId);
        long scheduleId = scheduleService.findLinkedScheduleForUpdate(itemId).orElseThrow().scheduleId();
        assertThat(scheduleService.findActiveScheduleIds(List.of(scheduleId, -1L))).containsExactly(scheduleId);

        scheduleService.deleteForSync(scheduleId);

        assertThat(scheduleService.findLinkedScheduleForUpdate(itemId)).isEmpty();
        assertThat(scheduleService.findActiveScheduleForUpdate(scheduleId)).isEmpty();
        assertThat(scheduleService.findActiveScheduleIds(List.of(scheduleId))).isEmpty();
        assertThat(scheduleService.findActiveScheduleIds(List.of())).isEmpty();
    }

    private Optional<ScheduleSyncValue> preview(String fieldType, String sourceValue, String text,
            String dateType, String startIso, String endIso) {
        return scheduleService.previewFromConfirmedValue(fieldType, sourceValue, text, dateType, startIso, endIso);
    }

    private long insertConfirmedItem(String fieldType, String text, String dateType, String startIso, String endIso) {
        jdbcTemplate.update(
                """
                INSERT INTO analysis_items (
                    job_id, field_type, ai_item_id, sort_order, item_status, source_value, normalized_value,
                    evidence_quote, source_location, review_required, review_reasons, excluded, confirmation_status,
                    confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES (?, ?, 'AI-1', 1, 'PRESENT', ?, NULL, '근거', JSON_OBJECT('locatorType', 'pdf_text'),
                    FALSE, JSON_ARRAY(), FALSE, 'CONFIRMED',
                    JSON_OBJECT('text', ?, 'normalizedValue',
                        JSON_OBJECT('dateType', ?, 'startIso', ?, 'endIso', ?)),
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                jobId, fieldType, text, text, dateType, startIso, endIso);
        return lastId();
    }

    private long lastId() {
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
