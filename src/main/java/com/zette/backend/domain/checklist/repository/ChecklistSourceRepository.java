package com.zette.backend.domain.checklist.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 체크리스트를 만들 때 분석 도메인의 {@code analysis_jobs}, {@code analysis_items}를 읽는다. 읽기만 한다.
 * 확정값은 {@code {"text": ..., "normalizedValue": ...}} 모양이다.
 */
@Repository
public class ChecklistSourceRepository {

    private final JdbcTemplate jdbcTemplate;

    public ChecklistSourceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 본인의 분석 작업을 잠그고 파일명을 읽는다. 같은 작업으로 체크리스트를 동시에 만들지 않도록, 트랜잭션이 끝날 때까지
     * 같은 작업의 다른 요청은 기다린다. 일정 생성도 같은 행을 잠근다.
     */
    public Optional<String> lockOwnedJob(long userId, long jobId) {
        return jdbcTemplate.query(
                        "SELECT file_name FROM analysis_jobs WHERE id = ? AND user_id = ? FOR UPDATE",
                        (resultSet, rowNum) -> resultSet.getString("file_name"),
                        jobId,
                        userId)
                .stream()
                .findFirst();
    }

    /** 확정했고 제외하지 않은 서류·할 일 항목. 서류 → 할 일, 각각 분석 결과의 정렬 순서대로. */
    public List<SourceItem> findConfirmedItems(long jobId) {
        return jdbcTemplate.query(
                """
                SELECT id,
                       field_type,
                       source_value,
                       title,
                       CASE WHEN JSON_TYPE(JSON_EXTRACT(confirmed_value, '$.text')) = 'STRING'
                            THEN JSON_UNQUOTE(JSON_EXTRACT(confirmed_value, '$.text'))
                       END AS confirmed_text
                FROM analysis_items
                WHERE job_id = ?
                  AND excluded = FALSE
                  AND confirmation_status = 'CONFIRMED'
                  AND field_type IN ('REQUIRED_DOCUMENT', 'REQUIRED_ACTION')
                ORDER BY CASE field_type WHEN 'REQUIRED_DOCUMENT' THEN 0 ELSE 1 END, sort_order, id
                """,
                (resultSet, rowNum) -> new SourceItem(
                        resultSet.getLong("id"),
                        resultSet.getString("confirmed_text"),
                        resultSet.getString("source_value"),
                        resultSet.getString("title")),
                jobId);
    }

    public record SourceItem(long id, String confirmedText, String sourceValue, String title) {
    }
}
