package com.zette.backend.domain.analysis.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 문서 목록에 보여 줄 일정 수와 확정된 마감을 일정 도메인의 {@code schedules} 테이블에서 읽는다. 읽기만 한다.
 * 삭제된 일정({@code deleted_at})은 제외한다.
 */
@Repository
public class AnalysisScheduleSummaryRepository {

    private final JdbcTemplate jdbcTemplate;

    public AnalysisScheduleSummaryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** @return 작업 ID별 일정 수 */
    public Map<Long, Long> countByJob(long userId) {
        Map<Long, Long> counts = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT job_id, COUNT(*) AS schedule_count
                FROM schedules
                WHERE user_id = ? AND deleted_at IS NULL
                GROUP BY job_id
                """,
                resultSet -> {
                    counts.put(resultSet.getLong("job_id"), resultSet.getLong("schedule_count"));
                },
                userId);
        return counts;
    }

    public List<ScheduleDeadline> findDeadlines(long userId) {
        return jdbcTemplate.query(
                """
                SELECT job_id, deadline_at, all_day
                FROM schedules
                WHERE user_id = ? AND deleted_at IS NULL AND type = 'DEADLINE' AND deadline_at IS NOT NULL
                """,
                (resultSet, rowNum) -> {
                    Timestamp deadlineAt = resultSet.getTimestamp("deadline_at");
                    return new ScheduleDeadline(
                            resultSet.getLong("job_id"), deadlineAt.toInstant(), resultSet.getBoolean("all_day"));
                },
                userId);
    }

    /** @param allDay 시각 없이 날짜만 있는 마감. {@code deadlineAt}은 그날 0시(한국 시간)다. */
    public record ScheduleDeadline(long jobId, Instant deadlineAt, boolean allDay) {
    }
}
