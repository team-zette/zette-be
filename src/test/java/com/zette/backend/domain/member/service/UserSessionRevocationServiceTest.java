package com.zette.backend.domain.member.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.auth.repository.OAuthAccountRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings({"rawtypes", "unchecked"})
class UserSessionRevocationServiceTest {

    @Mock
    private OAuthAccountRepository oauthAccountRepository;

    @Mock
    private FindByIndexNameSessionRepository sessionRepository;

    @Test
    void revokesSessionsForAllLinkedProviderAccounts() {
        when(oauthAccountRepository.findProviderUserIdsByUserId(7L))
                .thenReturn(List.of("google-user", "kakao-user"));
        when(sessionRepository.findByPrincipalName("google-user"))
                .thenReturn(Map.of("session-1", mock(Session.class)));
        when(sessionRepository.findByPrincipalName("kakao-user"))
                .thenReturn(Map.of("session-2", mock(Session.class)));

        new UserSessionRevocationService(oauthAccountRepository, sessionRepository)
                .revokeAllAfterCommit(7L);

        verify(sessionRepository).deleteById("session-1");
        verify(sessionRepository).deleteById("session-2");
    }
}
