package com.zette.backend.domain.schedule.service;

import com.zette.backend.domain.schedule.dto.request.UpdateScheduleRequest;
import com.zette.backend.domain.schedule.dto.response.CreateSchedulesResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleResponse;
import com.zette.backend.domain.schedule.dto.response.SkippedScheduleItemResponse;
import com.zette.backend.domain.schedule.exception.ScheduleApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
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
            throw new ScheduleApiException(HttpStatus.CONFLICT, "NO_CONFIRMED_ITEMS", "일정으로 만들 확정 항목이 없습니다.");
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
                SELECT id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day
                FROM schedules
                WHERE user_id = ? AND deleted_at IS NULL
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

    private AnalysisJob findOwnedJobForUpdate(long userId, long jobId) {
        List<AnalysisJob> jobs = jdbcTemplate.query(
                "SELECT id, schedules_generated_at FROM analysis_jobs WHERE id = ? AND user_id = ? FOR UPDATE",
                (resultSet, rowNum) -> new AnalysisJob(resultSet.getLong("id"), resultSet.getTimestamp("schedules_generated_at")),
                jobId,
                userId);
        if (jobs.isEmpty()) {
            throw new ScheduleApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "분석 작업을 찾을 수 없습니다.");
        }
        return jobs.getFirst();
    }

    private ScheduleResponse findOwnedScheduleForUpdate(long userId, long scheduleId) {
        List<ScheduleResponse> schedules = jdbcTemplate.query(
                """
                SELECT id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day
                FROM schedules
                WHERE id = ? AND user_id = ? AND deleted_at IS NULL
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
                SELECT id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day
                FROM schedules
                WHERE id = ? AND user_id = ? AND deleted_at IS NULL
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

        String name = item.confirmedText();
        if (name == null || name.isBlank()) {
            name = item.sourceValue();
        }
        if (name == null || name.isBlank()) {
            throw new ScheduleApiException(HttpStatus.CONFLICT, "NO_CONFIRMED_ITEMS", "일정 이름을 만들 수 있는 확정값이 없습니다.");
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
                SELECT id, job_id, source_item_id, type, name, start_at, end_at, deadline_at, all_day
                FROM schedules
                WHERE job_id = ? AND deleted_at IS NULL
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

    private ScheduleApiException invalidRequest(String message) {
        return new ScheduleApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message);
    }

    private ScheduleApiException notFoundSchedule() {
        return new ScheduleApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "일정을 찾을 수 없습니다.");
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
                formatDate(resultSet, "deadline_at", allDay));
    }

    private String scheduleType(String type) {
        return FINAL_DEADLINE.equals(type) ? DEADLINE : type;
    }

    private String formatDate(ResultSet resultSet, String columnName, boolean allDay) throws SQLException {
        Timestamp timestamp = resultSet.getTimestamp(columnName);
        if (timestamp == null) {
            return null;
        }
        if (allDay) {
            return timestamp.toInstant().atZone(SERVICE_TIME_ZONE).toLocalDate().toString();
        }
        return timestamp.toInstant().atZone(SERVICE_TIME_ZONE).toOffsetDateTime().toString();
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
