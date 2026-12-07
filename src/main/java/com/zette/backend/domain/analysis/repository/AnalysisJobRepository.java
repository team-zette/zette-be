package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisJobRepository extends JpaRepository<AnalysisJob, Long> {

    Optional<AnalysisJob> findByIdAndUserId(Long id, Long userId);

    Page<AnalysisJob> findByUserId(Long userId, Pageable pageable);

    /** 종료 처리(결과 저장, 시간초과)가 겹치지 않도록 작업 행을 잠그고 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from AnalysisJob j where j.id = :id")
    Optional<AnalysisJob> findByIdForUpdate(Long id);

    @Query("select j.id from AnalysisJob j where j.status = :status and j.deadlineAt <= :now")
    List<Long> findIdsByStatusAndDeadlineReached(AnalysisJobStatus status, Instant now);
}
