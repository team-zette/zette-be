package com.zette.backend.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.auth.entity.OAuthAccount;
import com.zette.backend.domain.auth.entity.OAuthProvider;
import com.zette.backend.domain.auth.repository.OAuthAccountRepository;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

@ExtendWith(MockitoExtension.class)
class OAuthLoginServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private OAuthAccountRepository oauthAccountRepository;

    @Mock
    private OidcUser oidcUser;

    @InjectMocks
    private OAuthLoginService oauthLoginService;

    @Test
    void createsUserAndGoogleAccountForNewProviderUser() {
        when(oidcUser.getSubject()).thenReturn("google-sub-123");
        when(oidcUser.getEmail()).thenReturn("user@example.com");
        when(oidcUser.getFullName()).thenReturn("홍길동");
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.empty());
        User savedUser = User.create("user@example.com", "홍길동", Instant.now());
        when(userRepository.save(any(User.class))).thenReturn(savedUser);

        User result = oauthLoginService.loginWithGoogle(oidcUser);

        assertThat(result).isSameAs(savedUser);
        verify(userRepository).save(any(User.class));
        verify(oauthAccountRepository).save(any(OAuthAccount.class));
    }

    @Test
    void updatesExistingUserWithoutCreatingAnotherAccount() {
        when(oidcUser.getSubject()).thenReturn("google-sub-123");
        when(oidcUser.getEmail()).thenReturn("updated@example.com");
        when(oidcUser.getFullName()).thenReturn("업데이트된 이름");
        OAuthAccount account = OAuthAccount.link(
                1L, OAuthProvider.GOOGLE, "google-sub-123", Instant.parse("2026-12-09T01:00:00Z"));
        User user = User.create("old@example.com", "이전 이름", Instant.parse("2026-12-09T01:00:00Z"));
        when(oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.of(account));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        User result = oauthLoginService.loginWithGoogle(oidcUser);

        assertThat(result).isSameAs(user);
        assertThat(user.getEmail()).isEqualTo("updated@example.com");
        assertThat(user.getName()).isEqualTo("업데이트된 이름");
        verify(userRepository).findById(1L);
    }
}
