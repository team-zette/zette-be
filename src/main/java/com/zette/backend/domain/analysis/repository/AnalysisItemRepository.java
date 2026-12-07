package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisItem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisItemRepository extends JpaRepository<AnalysisItem, Long> {

    List<AnalysisItem> findByJobIdOrderBySortOrderAscIdAsc(Long jobId);

    /**
     * 항목이 속한 분석 작업의 소유자일 때만 조회한다. 같은 항목을 동시에 수정해도 앞선 변경이 덮어써지지 않도록
     * 항목 행을 잠근다. 작업 행은 서브쿼리로 확인하므로 잠기지 않는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from AnalysisItem i
            where i.id = :itemId
              and exists (select 1 from AnalysisJob j where j.id = i.jobId and j.userId = :userId)
            """)
    Optional<AnalysisItem> findByIdAndOwnerIdForUpdate(Long itemId, Long userId);
}
