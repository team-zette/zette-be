package com.zette.backend.domain.admin.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@ActiveProfiles("local")
@SpringBootTest
class UserDailyActivityRepositoryTest {

    private static final long FIRST_USER_ID = 9001L;
    private static final long SECOND_USER_ID = 9002L;

    @Autowired
    private UserDailyActivityRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanup() {
        jdbcTemplate.update(
                "DELETE FROM user_daily_activities WHERE user_id IN (?, ?)", FIRST_USER_ID, SECOND_USER_ID);
    }

    @Test
    @Transactional
    void countsEachActiveUserOnceAcrossMultipleDays() {
        repository.insertIfAbsent(FIRST_USER_ID, LocalDate.of(2026, 12, 1), Instant.parse("2026-12-01T01:00:00Z"));
        repository.insertIfAbsent(FIRST_USER_ID, LocalDate.of(2026, 12, 2), Instant.parse("2026-12-02T01:00:00Z"));
        repository.insertIfAbsent(SECOND_USER_ID, LocalDate.of(2026, 12, 1), Instant.parse("2026-12-01T02:00:00Z"));

        assertThat(repository.countActiveUsers(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2))).isEqualTo(2);
    }
}
