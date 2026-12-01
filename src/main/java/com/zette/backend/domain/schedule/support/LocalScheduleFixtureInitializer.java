package com.zette.backend.domain.schedule.support;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Profile("local")
@Component
public class LocalScheduleFixtureInitializer {

    public LocalScheduleFixtureInitializer(JdbcTemplate jdbcTemplate) {
        jdbcTemplate.update(
                """
                INSERT IGNORE INTO users (id, email, name, role, status, created_at, updated_at)
                VALUES (1, 'local-schedule@example.test', '로컬 일정 테스트 사용자', 'USER', 'ACTIVE',
                        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
        jdbcTemplate.update(
                """
                INSERT IGNORE INTO analysis_jobs (
                    id, user_id, file_name, file_type, status, created_at, deadline_at, completed_at
                ) VALUES (
                    1001, 1, 'local-schedule-fixture.pdf', 'PDF', 'SUCCEEDED',
                    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
                )
                """);
        jdbcTemplate.update(
                """
                INSERT IGNORE INTO analysis_items (
                    id, job_id, field_type, ai_item_id, sort_order, item_status, source_value,
                    normalized_value, evidence_quote, source_location, review_required, review_reasons,
                    excluded, confirmation_status, confirmed_value, confirmed_at, created_at, updated_at
                ) VALUES
                    (1101, 1001, 'PERIOD', 'PER-LOCAL-001', 1, 'PRESENT', '로컬 지원사업 신청 기간',
                     JSON_OBJECT('dateType', 'date_range', 'startIso', '2026-12-10', 'endIso', '2026-12-20'),
                     '테스트 문서의 신청 기간', JSON_OBJECT('locatorType', 'document_scope'), FALSE, JSON_ARRAY(),
                     FALSE, 'CONFIRMED',
                     JSON_OBJECT('text', '로컬 지원사업 신청 기간', 'normalizedValue',
                         JSON_OBJECT('dateType', 'date_range', 'startIso', '2026-12-10', 'endIso', '2026-12-20')),
                     CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)),
                    (1102, 1001, 'FINAL_DEADLINE', 'DL-LOCAL-001', 1, 'PRESENT', '로컬 지원사업 서류 제출 마감',
                     JSON_OBJECT('dateType', 'exact_datetime', 'startIso', '2026-12-31T18:00:00+09:00'),
                     '테스트 문서의 마감 시각', JSON_OBJECT('locatorType', 'document_scope'), FALSE, JSON_ARRAY(),
                     FALSE, 'CONFIRMED',
                     JSON_OBJECT('text', '로컬 지원사업 서류 제출 마감', 'normalizedValue',
                         JSON_OBJECT('dateType', 'exact_datetime', 'startIso', '2026-12-31T18:00:00+09:00')),
                     CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """);
    }
}
