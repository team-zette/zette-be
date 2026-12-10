package com.zette.backend.domain.member.service;

import com.zette.backend.domain.auth.repository.OAuthAccountRepository;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 사용자의 모든 OAuth 세션을 폐기한다. */
@Service
public class UserSessionRevocationService {

    private final OAuthAccountRepository oauthAccountRepository;
    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    public UserSessionRevocationService(
            OAuthAccountRepository oauthAccountRepository,
            FindByIndexNameSessionRepository<? extends Session> sessionRepository) {
        this.oauthAccountRepository = oauthAccountRepository;
        this.sessionRepository = sessionRepository;
    }

    public void revokeAllAfterCommit(Long userId) {
        Set<String> sessionIds = new LinkedHashSet<>();
        oauthAccountRepository.findProviderUserIdsByUserId(userId).forEach(providerUserId ->
                sessionIds.addAll(sessionRepository.findByPrincipalName(providerUserId).keySet()));
        if (sessionIds.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            sessionIds.forEach(sessionRepository::deleteById);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sessionIds.forEach(sessionRepository::deleteById);
            }
        });
    }
}
