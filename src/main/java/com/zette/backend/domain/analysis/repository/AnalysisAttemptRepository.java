package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisAttempt;
import com.zette.backend.domain.analysis.entity.AnalysisAttemptStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisAttemptRepository extends JpaRepository<AnalysisAttempt, Long> {

    Optional<AnalysisAttempt> findTopByJobIdOrderByAttemptNoDesc(Long jobId);

    boolean existsByJobIdAndStatus(Long jobId, AnalysisAttemptStatus status);

    /** 사용자의 작업 중 이 상태인 시도가 있는 작업 ID. */
    @Query("""
            select distinct a.jobId from AnalysisAttempt a, AnalysisJob j
            where j.id = a.jobId and j.userId = :userId and a.status = :status
            """)
    List<Long> findJobIdsByUserIdAndStatus(Long userId, AnalysisAttemptStatus status);
}
