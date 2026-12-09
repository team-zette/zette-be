package com.zette.backend.domain.member.service;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.analysis.service.AnalysisFileStorage;
import com.zette.backend.domain.auth.repository.OAuthAccountRepository;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 사용자 계정과 현재 P0 범위의 연결 데이터를 영구 삭제한다. */
@Service
public class MemberAccountDeletionService {

    private final UserRepository userRepository;
    private final OAuthAccountRepository oauthAccountRepository;
    private final AnalysisJobRepository analysisJobRepository;
    private final AnalysisFileStorage analysisFileStorage;
    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    public MemberAccountDeletionService(
            UserRepository userRepository,
            OAuthAccountRepository oauthAccountRepository,
            AnalysisJobRepository analysisJobRepository,
            AnalysisFileStorage analysisFileStorage,
            FindByIndexNameSessionRepository<? extends Session> sessionRepository) {
        this.userRepository = userRepository;
        this.oauthAccountRepository = oauthAccountRepository;
        this.analysisJobRepository = analysisJobRepository;
        this.analysisFileStorage = analysisFileStorage;
        this.sessionRepository = sessionRepository;
    }

    /**
     * 처리 중인 분석 작업을 먼저 잠근 뒤 계정과 연결 데이터를 삭제한다.
     *
     * <p>분석 결과 반영은 같은 작업 행을 잠그므로, 이 메서드가 작업을 삭제한 뒤 도착한 결과는
     * {@code AnalysisRecorder}에서 저장되지 않는다. 독립 통계 테이블은 사용자 FK가 없어 보존된다.
     */
    @Transactional
    public void deleteAccount(Long userId, String currentSessionId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "사용자를 찾을 수 없습니다."));

        List<Long> processingJobIds = analysisJobRepository
                .findAllByUserIdAndStatusForUpdate(userId, AnalysisJobStatus.PROCESSING)
                .stream()
                .map(AnalysisJob::getId)
                .toList();
        List<String> providerUserIds = oauthAccountRepository.findProviderUserIdsByUserId(userId);
        Set<String> sessionIds = findSessionIds(currentSessionId, providerUserIds);

        userRepository.delete(user);
        deleteSessionsAfterCommit(sessionIds);
        deleteTemporaryFilesAfterCommit(processingJobIds);
    }

    private Set<String> findSessionIds(String currentSessionId, List<String> providerUserIds) {
        Set<String> sessionIds = new LinkedHashSet<>();
        if (currentSessionId != null) {
            sessionIds.add(currentSessionId);
        }
        for (String providerUserId : providerUserIds) {
            sessionIds.addAll(sessionRepository.findByPrincipalName(providerUserId).keySet());
        }
        return sessionIds;
    }

    private void deleteSessionsAfterCommit(Set<String> sessionIds) {
        if (sessionIds.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sessionIds.forEach(sessionRepository::deleteById);
            }
        });
    }

    private void deleteTemporaryFilesAfterCommit(List<Long> processingJobIds) {
        if (processingJobIds.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                processingJobIds.forEach(analysisFileStorage::delete);
            }
        });
    }
}
