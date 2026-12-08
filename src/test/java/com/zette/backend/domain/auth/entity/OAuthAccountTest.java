package com.zette.backend.domain.auth.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class OAuthAccountTest {

    @Test
    void linksProviderUserIdToUser() {
        Instant createdAt = Instant.parse("2026-12-09T01:00:00Z");

        OAuthAccount account = OAuthAccount.link(1L, OAuthProvider.GOOGLE, "google-sub-123", createdAt);

        assertThat(account.getUserId()).isEqualTo(1L);
        assertThat(account.getProvider()).isEqualTo(OAuthProvider.GOOGLE);
        assertThat(account.getProviderUserId()).isEqualTo("google-sub-123");
        assertThat(account.getCreatedAt()).isEqualTo(createdAt);
    }
}
