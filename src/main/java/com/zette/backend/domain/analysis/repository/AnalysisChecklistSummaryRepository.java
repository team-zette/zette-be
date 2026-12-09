package com.zette.backend.domain.analysis.repository;

import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 문서 목록에 보여 줄 할 일 수를 체크리스트 도메인의 {@code checklists}·{@code checklist_items} 테이블에서 읽는다.
 * 읽기만 한다. 삭제한 체크리스트 항목({@code deleted_at})은 제외한다.
 */
@Repository
public class AnalysisChecklistSummaryRepository {

    private final JdbcTemplate jdbcTemplate;

    public AnalysisChecklistSummaryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** @return 작업 ID별 할 일 수. 체크리스트가 없거나 항목이 모두 삭제된 작업은 결과에 없다. */
    public Map<Long, TodoCounts> countTodosByJob(long userId) {
        Map<Long, TodoCounts> counts = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT c.job_id, COUNT(*) AS todo_count, SUM(ci.completed) AS done_count
                FROM checklists c
                JOIN checklist_items ci ON ci.checklist_id = c.id AND ci.deleted_at IS NULL
                WHERE c.user_id = ?
                GROUP BY c.job_id
                """,
                resultSet -> {
                    counts.put(
                            resultSet.getLong("job_id"),
                            new TodoCounts(resultSet.getLong("todo_count"), resultSet.getLong("done_count")));
                },
                userId);
        return counts;
    }

    /**
     * @param todoCount 체크리스트 전체 항목 수 (완료 포함)
     * @param doneCount 그중 완료한 항목 수
     */
    public record TodoCounts(long todoCount, long doneCount) {

        public static final TodoCounts NONE = new TodoCounts(0, 0);
    }
}
