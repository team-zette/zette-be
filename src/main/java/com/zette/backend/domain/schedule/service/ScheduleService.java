package com.zette.backend.domain.schedule.service;

import com.zette.backend.domain.schedule.dto.request.UpdateScheduleRequest;
import com.zette.backend.domain.schedule.dto.response.CreateSchedulesResponse;
import com.zette.backend.domain.schedule.dto.response.GoogleCalendarSyncResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleResponse;
import com.zette.backend.domain.schedule.dto.response.SkippedScheduleItemResponse;
import com.zette.backend.domain.schedule.exception.ScheduleErrorCode;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class ScheduleService {

    private static final String PERIOD = "PERIOD";
    private static final String FINAL_DEADLINE = "FINAL_DEADLINE";
    private static final String DEADLINE = "DEADLINE";
    private static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");

    private final JdbcTemplate jdbcTemplate;
    public ScheduleService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public CreateSchedulesResponse createSchedules(long userId, long jobId) {
        AnalysisJob job = findOwnedJobForUpdate(userId, jobId);
        if (job.schedulesGeneratedAt() != null) {
            return new CreateSchedulesResponse(findSchedules(jobId), List.of(), false);
        }

        List<AnalysisItem> items = findConfirmedDateItems(jobId);
        if (items.isEmpty()) {
            throw new BusinessException(ScheduleErrorCode.NO_CONFIRMED_ITEMS);
        }

        List<ScheduleResponse> schedules = new ArrayList<>();
        List<SkippedScheduleItemResponse> skippedItems = new ArrayList<>();
        for (AnalysisItem item : items) {
            ScheduleDraft draft = toScheduleDraft(item);
            if (draft == null) {
                skippedItems.add(new SkippedScheduleItemResponse(item.id(), "NO_FIXED_DATE"));
                continue;
            }
            long scheduleId = insertSchedule(userId, jobId, item.id(), draft);
            schedules.add(new ScheduleResponse(
                    scheduleId,
                    jobId,
                    item.id(),
                    draft.type(),
                    draft.name(),
                    draft.startDate(),
                    draft.endDate(),
                    draft.deadlineText()));
        }

        jdbcTemplate.update(
                "UPDATE analysis_jobs SET schedules_generated_at = CURRENT_TIMESTAMP(6) WHERE id = ?",
                jobId);
        return new CreateSchedulesResponse(schedules, skippedItems, true);
    }

    @Transactional(readOnly = true)
    public List<ScheduleResponse> getSchedules(long userId, String fromText, String toText) {
        LocalDate from = parseQueryDate(fromText, "from");
        LocalDate to = parseQueryDate(toText, "to");
        if (from != null && to != null && from.isAfter(to)) {
            throw invalidRequest("from은 to보다 늦을 수 없습니다.");
        }

        StringBuilder query = new StringBuilder("""
                SELECT s.id, s.job_id, s.source_item_id, s.type, s.name, s.start_at, s.end_at, s.deadline_at, s.all_day,
                       e.external_event_id, e.last_result, e.synced_at
                FROM schedules s
                LEFT JOIN external_calendar_events e
                    ON e.schedule_id = s.id AND e.provider = 'GOOGLE'
                WHERE s.user_id = ? AND s.deleted_at IS NULL
                """);
        List<Object> parameters = new ArrayList<>();
        parameters.add(userId);
        if (from != null) {
            query.append(" AND COALESCE(deadline_at, end_at, start_at) >= ?");
            parameters.add(toTimestamp(from));
        }
        if (to != null) {
            query.append(" AND COALESCE(start_at, deadline_at, end_at) < ?");
            parameters.add(toTimestamp(to.plusDays(1)));
        }
        query.append(" ORDER BY COALESCE(start_at, deadline_at, end_at), id");

        return jdbcTemplate.query(query.toString(), this::toScheduleResponse, parameters.toArray());
    }

    @Transactional
    public ScheduleResponse updateSchedule(long userId, long scheduleId, UpdateScheduleRequest request) {
        boolean updateName = request.name() != null;
        boolean updateDeadline = request.deadline() != null;
        if (!updateName && !updateDeadline) {
            throw invalidRequest("수정할 값을 하나 이상 입력해 주세요.");
        }

        String name = updateName ? parseName(request.name()) : null;
        DateValue deadline = updateDeadline ? parseDeadline(request.deadline()) : null;
        ScheduleResponse schedule = findOwnedScheduleForUpdate(userId, scheduleId);
        if (updateDeadline && !DEADLINE.equals(schedule.type())) {
            throw invalidRequest("기간 일정의 날짜는 수정할 수 없습니다.");
        }

        StringBuilder query = new StringBuilder("UPDATE schedules SET ");
        List<Object> parameters = new ArrayList<>();
        if (updateName) {
            query.append("name = ?");
            parameters.add(name);
        }
        if (updateDeadline) {
            if (updateName) {
                query.append(", ");
            }
            query.append("deadline_at = ?, all_day = ?");
            parameters.add(deadline.timestamp());
            parameters.add(deadline.allDay());
        }
        query.append(", updated_at = CURRENT_TIMESTAMP(6) WHERE id = ?");
        parameters.add(scheduleId);
        jdbcTemplate.update(query.toString(), parameters.toArray());
        return findOwnedSchedule(userId, scheduleId);
    }

    @Transactional
    public void deleteSchedule(long userId, long scheduleId) {
        int updatedRows = jdbcTemplate.update(
                """
                UPDATE schedules
                SET deleted_at = CURRENT_TIMESTAMP(6), updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ? AND user_id = ? AND deleted_at IS NULL
                """,
                scheduleId,
                userId);
        if (updatedRows == 0) {
            throw notFoundSchedule();
        }
    }

    /**
     * 반영 대기 변경용. 분석 항목의 확정값으로 만들 일정 값을 계산만 한다 (일정 생성과 같은 규칙, DB 변경 없음).
     * 확정 날짜가 없는 등 일정을 만들 수 없으면 empty.
     */
    public Optional<ScheduleSyncValue> previewFromConfirmedValue(
            String fieldType, String title, String sourceValue, String confirmedText, String dateType, String startIso,
            String endIso) {
        if (!PERIOD.equals(fieldType) && !FINAL_DEADLINE.equals(fieldType)) {
            return Optional.empty();
        }
        boolean hasName = (title != null && !title.isBlank())
                || (confirmedText != null && !confirmedText.isBlank())
                || (sourceValue != null && !sourceValue.isBlank());
        if (!hasName) {
            return Optional.empty();
        }
        ScheduleDraft draft = toScheduleDraft(
                new AnalysisItem(0L, fieldType, sourceValue, title, confirmedText, dateType, startIso, endIso));
        if (draft == null) {
            return Optional.empty();
        }
        return Optional.of(new ScheduleSyncValue(
                draft.type(),
                draft.name(),
                format(draft.start(), draft.allDay()),
                format(draft.end(), draft.allDay()),
                format(draft.deadlineDateValue(), draft.allDay())));
    }

    /** 기존 내부 호출 호환용. AI 제목이 없는 레거시 분석 항목은 확정 text를 일정 이름으로 사용한다. */
    public Optional<ScheduleSyncValue> previewFromConfirmedValue(
            String fieldType, String sourceValue, String confirmedText, String dateType, String startIso,
            String endIso) {
        return previewFromConfirmedValue(fieldType, null, sourceValue, confirmedText, dateType, startIso, endIso);
    }

    /** 반영 대기 변경용. 분석 항목으로 만든 삭제되지 않은 일정을 잠그고 읽는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ScheduleSyncTarget> findLinkedScheduleForUpdate(long sourceItemId) {
        return jdbcTemplate.query(
                        """
                        SELECT id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day,
                               NULL AS external_event_id, NULL AS last_result, NULL AS synced_at
                        FROM schedules
                        WHERE source_item_id = ? AND deleted_at IS NULL
                        FOR UPDATE
                        """,
                        this::toScheduleResponse,
                        sourceItemId)
                .stream()
                .findFirst()
                .map(schedule -> new ScheduleSyncTarget(schedule.scheduleId(), toSyncValue(schedule)));
    }

    /** 반영 대기 변경용. 삭제되지 않은 일정을 잠그고 읽는다. 소유자 확인은 호출하는 쪽에서 끝낸 상태다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ScheduleSyncValue> findActiveScheduleForUpdate(long scheduleId) {
        return jdbcTemplate.query(
                        """
                        SELECT id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day,
                               NULL AS external_event_id, NULL AS last_result, NULL AS synced_at
                        FROM schedules
                        WHERE id = ? AND deleted_at IS NULL
                        FOR UPDATE
                        """,
                        this::toScheduleResponse,
                        scheduleId)
                .stream()
                .findFirst()
                .map(this::toSyncValue);
    }

    /** 반영 대기 변경용. 주어진 ID 중 삭제되지 않은 일정 ID. */
    public Set<Long> findActiveScheduleIds(Collection<Long> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Set.of();
        }
        String placeholders = String.join(", ", Collections.nCopies(scheduleIds.size(), "?"));
        return new HashSet<>(jdbcTemplate.queryForList(
                "SELECT id FROM schedules WHERE deleted_at IS NULL AND id IN (" + placeholders + ")",
                Long.class,
                scheduleIds.toArray()));
    }

    /** 반영 대기 변경용. 일정을 주어진 값으로 덮어쓴다 (사용자가 고친 값도 덮어씀). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void overwriteForSync(long scheduleId, ScheduleSyncValue value) {
        DateValue start = parseDate(value.startDate());
        DateValue end = parseDate(value.endDate());
        DateValue deadline = parseDate(value.deadline());
        boolean allDay = (start == null || start.allDay())
                && (end == null || end.allDay())
                && (deadline == null || deadline.allDay());
        jdbcTemplate.update(
                """
                UPDATE schedules
                SET type = ?, name = ?, start_at = ?, end_at = ?, deadline_at = ?, all_day = ?,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                """,
                value.type(),
                value.name(),
                start == null ? null : start.timestamp(),
                end == null ? null : end.timestamp(),
                deadline == null ? null : deadline.timestamp(),
                allDay,
                scheduleId);
    }

    /** 반영 대기 변경용. 일정 삭제 API와 같게 삭제 시각만 기록한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteForSync(long scheduleId) {
        jdbcTemplate.update(
                """
                UPDATE schedules
                SET deleted_at = CURRENT_TIMESTAMP(6), updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ? AND deleted_at IS NULL
                """,
                scheduleId);
    }

    private ScheduleSyncValue toSyncValue(ScheduleResponse schedule) {
        return new ScheduleSyncValue(
                schedule.type(), schedule.name(), schedule.startDate(), schedule.endDate(), schedule.deadline());
    }

    private String format(DateValue value, boolean allDay) {
        return value == null ? null : formatTimestamp(value.timestamp(), allDay);
    }

    private AnalysisJob findOwnedJobForUpdate(long userId, long jobId) {
        List<AnalysisJob> jobs = jdbcTemplate.query(
                "SELECT id, schedules_generated_at FROM analysis_jobs WHERE id = ? AND user_id = ? FOR UPDATE",
                (resultSet, rowNum) -> new AnalysisJob(resultSet.getLong("id"), resultSet.getTimestamp("schedules_generated_at")),
                jobId,
                userId);
        if (jobs.isEmpty()) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다.");
        }
        return jobs.getFirst();
    }

    private ScheduleResponse findOwnedScheduleForUpdate(long userId, long scheduleId) {
        List<ScheduleResponse> schedules = jdbcTemplate.query(
                """
                SELECT s.id, s.job_id, s.source_item_id, s.type, s.name, s.start_at, s.end_at, s.deadline_at, s.all_day,
                       e.external_event_id, e.last_result, e.synced_at
                FROM schedules s
                LEFT JOIN external_calendar_events e
                    ON e.schedule_id = s.id AND e.provider = 'GOOGLE'
                WHERE s.id = ? AND s.user_id = ? AND s.deleted_at IS NULL
                FOR UPDATE
                """,
                this::toScheduleResponse,
                scheduleId,
                userId);
        if (schedules.isEmpty()) {
            throw notFoundSchedule();
        }
        return schedules.getFirst();
    }

    private ScheduleResponse findOwnedSchedule(long userId, long scheduleId) {
        List<ScheduleResponse> schedules = jdbcTemplate.query(
                """
                SELECT s.id, s.job_id, s.source_item_id, s.type, s.name, s.start_at, s.end_at, s.deadline_at, s.all_day,
                       e.external_event_id, e.last_result, e.synced_at
                FROM schedules s
                LEFT JOIN external_calendar_events e
                    ON e.schedule_id = s.id AND e.provider = 'GOOGLE'
                WHERE s.id = ? AND s.user_id = ? AND s.deleted_at IS NULL
                """,
                this::toScheduleResponse,
                scheduleId,
                userId);
        if (schedules.isEmpty()) {
            throw notFoundSchedule();
        }
        return schedules.getFirst();
    }

    private List<AnalysisItem> findConfirmedDateItems(long jobId) {
        return jdbcTemplate.query(
                """
                SELECT id,
                       field_type,
                       source_value,
                       title,
                       JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.text')) AS confirmed_text,
                       COALESCE(
                           JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.normalizedValue.dateType')),
                           JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.dateType'))
                       ) AS date_type,
                       COALESCE(
                           JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.normalizedValue.startIso')),
                           JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.startIso'))
                       ) AS start_iso,
                       COALESCE(
                           JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.normalizedValue.endIso')),
                           JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.endIso'))
                       ) AS end_iso
                FROM analysis_items
                WHERE job_id = ?
                  AND excluded = FALSE
                  AND confirmation_status = 'CONFIRMED'
                  AND field_type IN (?, ?)
                ORDER BY field_type, sort_order, id
                """,
                (resultSet, rowNum) -> new AnalysisItem(
                        resultSet.getLong("id"),
                        resultSet.getString("field_type"),
                        resultSet.getString("source_value"),
                        resultSet.getString("title"),
                        resultSet.getString("confirmed_text"),
                        resultSet.getString("date_type"),
                        resultSet.getString("start_iso"),
                        resultSet.getString("end_iso")),
                jobId,
                PERIOD,
                FINAL_DEADLINE);
    }

    private ScheduleDraft toScheduleDraft(AnalysisItem item) {
        if (!isCreatableDateType(item.dateType())) {
            return null;
        }

        String name = scheduleName(item.title(), item.confirmedText(), item.sourceValue());
        if (name == null || name.isBlank()) {
            name = item.sourceValue();
        }
        if (name == null || name.isBlank()) {
            throw new BusinessException(ScheduleErrorCode.NO_CONFIRMED_ITEMS, "일정 이름을 만들 수 있는 확정값이 없습니다.");
        }

        if (PERIOD.equals(item.fieldType())) {
            DateValue start = parseDate(item.startIso());
            DateValue end = parseDate(item.endIso());
            if (start == null && end == null) {
                return null;
            }
            if (!"open_ended".equals(item.dateType()) && start == null) {
                return null;
            }
            if (!"open_ended".equals(item.dateType()) && end == null) {
                end = start;
            }
            boolean allDay = (start == null || start.allDay()) && (end == null || end.allDay());
            return new ScheduleDraft(PERIOD, name, start, end, null, allDay);
        }

        String deadlineValue = "date_range".equals(item.dateType()) ? item.endIso() : item.startIso();
        DateValue deadline = parseDate(deadlineValue);
        if (deadline == null) {
            return null;
        }
        return new ScheduleDraft(DEADLINE, name, null, null, deadline, deadline.allDay());
    }

    private String scheduleName(String title, String confirmedText, String sourceValue) {
        boolean edited = confirmedText != null && !confirmedText.isBlank()
                && !confirmedText.equals(sourceValue);
        if (edited) {
            return confirmedText.strip();
        }
        return firstNonBlank(title, confirmedText, sourceValue);
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    private boolean isCreatableDateType(String dateType) {
        return "exact_date".equals(dateType)
                || "exact_datetime".equals(dateType)
                || "time_unspecified".equals(dateType)
                || "date_range".equals(dateType)
                || "open_ended".equals(dateType);
    }

    private DateValue parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            if (value.length() == 10) {
                LocalDate date = LocalDate.parse(value);
                return new DateValue(toTimestamp(date), date.toString(), true);
            }
            OffsetDateTime dateTime = OffsetDateTime.parse(value);
            return new DateValue(
                    Timestamp.from(dateTime.toInstant()),
                    dateTime.toInstant().atZone(SERVICE_TIME_ZONE).toOffsetDateTime().toString(),
                    false);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private long insertSchedule(long userId, long jobId, long sourceItemId, ScheduleDraft draft) {
        jdbcTemplate.update(
                """
                INSERT INTO schedules (
                    user_id, job_id, source_item_id, type, name, start_at, end_at, deadline_at,
                    all_day, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """,
                userId,
                jobId,
                sourceItemId,
                draft.type(),
                draft.name(),
                draft.start() == null ? null : draft.start().timestamp(),
                draft.end() == null ? null : draft.end().timestamp(),
                draft.deadlineDateValue() == null ? null : draft.deadlineDateValue().timestamp(),
                draft.allDay());
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private List<ScheduleResponse> findSchedules(long jobId) {
        return jdbcTemplate.query(
                """
                SELECT s.id, s.job_id, s.source_item_id, s.type, s.name, s.start_at, s.end_at, s.deadline_at, s.all_day,
                       e.external_event_id, e.last_result, e.synced_at
                FROM schedules s
                LEFT JOIN external_calendar_events e
                    ON e.schedule_id = s.id AND e.provider = 'GOOGLE'
                WHERE s.job_id = ? AND s.deleted_at IS NULL
                ORDER BY id
                """,
                this::toScheduleResponse,
                jobId);
    }

    private LocalDate parseQueryDate(String value, String parameterName) {
        if (value == null) {
            return null;
        }
        if (value.isBlank()) {
            throw invalidRequest(parameterName + "은 YYYY-MM-DD 형식이어야 합니다.");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw invalidRequest(parameterName + "은 YYYY-MM-DD 형식이어야 합니다.");
        }
    }

    private BusinessException invalidRequest(String message) {
        return new BusinessException(CommonErrorCode.INVALID_REQUEST, message);
    }

    private BusinessException notFoundSchedule() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "일정을 찾을 수 없습니다.");
    }

    private String parseName(JsonNode name) {
        if (!name.isTextual() || name.textValue().isBlank() || name.textValue().length() > 255) {
            throw invalidRequest("name은 1자 이상 255자 이하의 문자열이어야 합니다.");
        }
        return name.textValue();
    }

    private DateValue parseDeadline(JsonNode deadline) {
        if (!deadline.isTextual()) {
            throw invalidRequest("deadline은 날짜 또는 오프셋을 포함한 시각 문자열이어야 합니다.");
        }
        DateValue value = parseDate(deadline.textValue());
        if (value == null) {
            throw invalidRequest("deadline은 YYYY-MM-DD 또는 오프셋을 포함한 시각 형식이어야 합니다.");
        }
        return value;
    }

    private ScheduleResponse toScheduleResponse(ResultSet resultSet, int rowNum) throws SQLException {
        boolean allDay = resultSet.getBoolean("all_day");
        return new ScheduleResponse(
                resultSet.getLong("id"),
                resultSet.getLong("job_id"),
                resultSet.getLong("source_item_id"),
                scheduleType(resultSet.getString("type")),
                resultSet.getString("name"),
                formatDate(resultSet, "start_at", allDay),
                formatDate(resultSet, "end_at", allDay),
                formatDate(resultSet, "deadline_at", allDay),
                resultSet.getString("external_event_id") == null
                        ? GoogleCalendarSyncResponse.notRegistered()
                        : new GoogleCalendarSyncResponse(
                                true,
                                resultSet.getString("last_result"),
                                timestamp(resultSet.getTimestamp("synced_at"))));
    }

    private String scheduleType(String type) {
        return FINAL_DEADLINE.equals(type) ? DEADLINE : type;
    }

    private String formatDate(ResultSet resultSet, String columnName, boolean allDay) throws SQLException {
        Timestamp timestamp = resultSet.getTimestamp(columnName);
        if (timestamp == null) {
            return null;
        }
        return formatTimestamp(timestamp, allDay);
    }

    private String formatTimestamp(Timestamp timestamp, boolean allDay) {
        if (allDay) {
            return timestamp.toInstant().atZone(SERVICE_TIME_ZONE).toLocalDate().toString();
        }
        return timestamp.toInstant().atZone(SERVICE_TIME_ZONE).toOffsetDateTime().toString();
    }

    private Instant timestamp(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private Timestamp toTimestamp(LocalDate date) {
        return Timestamp.from(date.atStartOfDay(SERVICE_TIME_ZONE).toInstant());
    }

    private record AnalysisJob(long id, Timestamp schedulesGeneratedAt) {
    }

    private record AnalysisItem(
            long id,
            String fieldType,
            String sourceValue,
            String title,
            String confirmedText,
            String dateType,
            String startIso,
            String endIso) {
    }

    private record DateValue(Timestamp timestamp, String apiValue, boolean allDay) {
    }

    private record ScheduleDraft(
            String type,
            String name,
            DateValue start,
            DateValue end,
            DateValue deadlineDateValue,
            boolean allDay) {

        private String startDate() {
            return start == null ? null : start.apiValue();
        }

        private String endDate() {
            return end == null ? null : end.apiValue();
        }

        private String deadlineText() {
            return deadlineDateValue == null ? null : deadlineDateValue.apiValue();
        }
    }
}
