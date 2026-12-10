package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisJobRepository extends JpaRepository<AnalysisJob, Long> {

    Optional<AnalysisJob> findByIdAndUserId(Long id, Long userId);

    List<AnalysisJob> findAllByUserId(Long userId);

    /** 회원 탈퇴와 분석 결과 반영이 겹치지 않도록 처리 중인 작업을 잠그고 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from AnalysisJob j where j.userId = :userId and j.status = :status order by j.id")
    List<AnalysisJob> findAllByUserIdAndStatusForUpdate(Long userId, AnalysisJobStatus status);

    /** 종료 처리(결과 저장, 시간초과)가 겹치지 않도록 작업 행을 잠그고 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from AnalysisJob j where j.id = :id")
    Optional<AnalysisJob> findByIdForUpdate(Long id);

    /**
     * 본인의 작업을 잠그고 조회한다. 확정과 체크리스트·일정 생성이 같은 작업 행을 먼저 잠가서, 동시에 와도 차례대로
     * 처리된다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from AnalysisJob j where j.id = :id and j.userId = :userId")
    Optional<AnalysisJob> findByIdAndUserIdForUpdate(Long id, Long userId);

    @Query("select j.id from AnalysisJob j where j.status = :status and j.deadlineAt <= :now")
    List<Long> findIdsByStatusAndDeadlineReached(AnalysisJobStatus status, Instant now);

    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatus(
            Instant from, Instant to, AnalysisJobStatus status);

    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatusAndFileType(
            Instant from, Instant to, AnalysisJobStatus status, AnalysisFileType fileType);

    List<AnalysisJob> findAllByCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatus(
            Instant from, Instant to, AnalysisJobStatus status);
}
