package com.zette.backend.domain.auth.service;

import com.zette.backend.domain.auth.entity.OAuthAccount;
import com.zette.backend.domain.auth.entity.OAuthProvider;
import com.zette.backend.domain.auth.repository.OAuthAccountRepository;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.repository.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OAuthLoginService {

    private final UserRepository userRepository;
    private final OAuthAccountRepository oauthAccountRepository;

    public OAuthLoginService(UserRepository userRepository, OAuthAccountRepository oauthAccountRepository) {
        this.userRepository = userRepository;
        this.oauthAccountRepository = oauthAccountRepository;
    }

    @Transactional
    public User loginWithGoogle(OidcUser oidcUser) {
        String providerUserId = oidcUser.getSubject();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Optional<OAuthAccount> existingAccount = oauthAccountRepository.findByProviderAndProviderUserId(
                OAuthProvider.GOOGLE, providerUserId);

        if (existingAccount.isPresent()) {
            User user = userRepository.findById(existingAccount.get().getUserId())
                    .orElseThrow(() -> new IllegalStateException("OAuth 계정의 사용자를 찾을 수 없습니다."));
            user.updateProfile(oidcUser.getEmail(), oidcUser.getFullName(), now);
            return user;
        }

        User user = userRepository.save(User.create(oidcUser.getEmail(), oidcUser.getFullName(), now));
        oauthAccountRepository.save(OAuthAccount.link(user.getId(), OAuthProvider.GOOGLE, providerUserId, now));
        return user;
    }

    @Transactional(readOnly = true)
    public Long findGoogleUserId(String providerUserId) {
        return oauthAccountRepository.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, providerUserId)
                .map(OAuthAccount::getUserId)
                .orElseThrow(() -> new IllegalStateException("Google OAuth 계정의 사용자를 찾을 수 없습니다."));
    }
}
