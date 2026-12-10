package com.zette.backend.domain.member.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

    @Test
    void createsActiveUserWithUserRole() {
        Instant now = Instant.parse("2026-12-09T01:00:00Z");

        User user = User.create("user@example.com", "홍길동", now);

        assertThat(user.getEmail()).isEqualTo("user@example.com");
        assertThat(user.getName()).isEqualTo("홍길동");
        assertThat(user.getRole()).isEqualTo(UserRole.USER);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getCreatedAt()).isEqualTo(now);
        assertThat(user.getUpdatedAt()).isEqualTo(now);
    }

    @Test
    void updatesProfileAndUpdatedAt() {
        Instant createdAt = Instant.parse("2026-12-09T01:00:00Z");
        Instant updatedAt = Instant.parse("2026-12-09T02:00:00Z");
        User user = User.create("old@example.com", "이전 이름", createdAt);

        user.updateProfile("new@example.com", "새 이름", updatedAt);

        assertThat(user.getEmail()).isEqualTo("new@example.com");
        assertThat(user.getName()).isEqualTo("새 이름");
        assertThat(user.getCreatedAt()).isEqualTo(createdAt);
        assertThat(user.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void changesStatusAndUpdatedAt() {
        Instant createdAt = Instant.parse("2026-12-09T01:00:00Z");
        Instant updatedAt = Instant.parse("2026-12-09T02:00:00Z");
        User user = User.create("user@example.com", "홍길동", createdAt);

        user.changeStatus(UserStatus.SUSPENDED, updatedAt);

        assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(user.getUpdatedAt()).isEqualTo(updatedAt);
        assertThat(user.isActive()).isFalse();
    }
}
