package com.zette.backend.domain.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.zette.backend.domain.auth.entity.OAuthAccount;
import com.zette.backend.domain.auth.entity.OAuthProvider;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.repository.UserRepository;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@ActiveProfiles("local")
@SpringBootTest
@Transactional
class OAuthAccountRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OAuthAccountRepository oauthAccountRepository;

    @Test
    void findsAccountByProviderAndProviderUserId() {
        Instant now = Instant.parse("2026-12-09T01:00:00Z");
        User user = userRepository.save(User.create("user@example.com", "홍길동", now));
        OAuthAccount account = oauthAccountRepository.save(
                OAuthAccount.link(user.getId(), OAuthProvider.GOOGLE, "google-sub-123", now));

        assertThat(oauthAccountRepository.findByProviderAndProviderUserId(
                        OAuthProvider.GOOGLE, "google-sub-123"))
                .get()
                .extracting(OAuthAccount::getId, OAuthAccount::getUserId)
                .containsExactly(account.getId(), user.getId());
    }
}
