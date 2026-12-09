package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisFieldType;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.ConfirmationStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisItemRepository extends JpaRepository<AnalysisItem, Long> {

    List<AnalysisItem> findByJobIdOrderBySortOrderAscIdAsc(Long jobId);

    /** 사용자의 분석 작업별 항목 수. 항목이 없는 작업은 결과에 없다. */
    @Query("""
            select new com.zette.backend.domain.analysis.repository.AnalysisItemCounts(
                i.jobId,
                sum(case when i.excluded = false then 1L else 0L end),
                sum(case when i.excluded = false and i.confirmationStatus = :confirmed then 1L else 0L end),
                sum(case when i.excluded = false and i.confirmationStatus <> :confirmed then 1L else 0L end),
                sum(case when i.excluded = true then 1L else 0L end),
                sum(case when i.excluded = false and i.fieldType = :todo then 1L else 0L end))
            from AnalysisItem i, AnalysisJob j
            where j.id = i.jobId and j.userId = :userId
            group by i.jobId
            """)
    List<AnalysisItemCounts> countByUserId(Long userId, ConfirmationStatus confirmed, AnalysisFieldType todo);

    default List<AnalysisItemCounts> countByUserId(Long userId) {
        return countByUserId(userId, ConfirmationStatus.CONFIRMED, AnalysisFieldType.REQUIRED_ACTION);
    }

    /** 사용자의 작업 전체에서 제외하지 않은 항목 중 해당 필드의 항목. */
    @Query("""
            select i from AnalysisItem i, AnalysisJob j
            where j.id = i.jobId and j.userId = :userId and i.fieldType = :fieldType and i.excluded = false
            """)
    List<AnalysisItem> findIncludedByUserIdAndFieldType(Long userId, AnalysisFieldType fieldType);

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

    /**
     * 작업의 항목 중 요청한 항목을 잠가서 조회한다. 확정하는 동안 같은 항목의 수정·확정은 기다린다.
     * 여러 요청이 서로를 기다리지 않도록 ID 순서로 잠근다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from AnalysisItem i where i.jobId = :jobId and i.id in :itemIds order by i.id")
    List<AnalysisItem> findByJobIdAndIdInForUpdate(Long jobId, Collection<Long> itemIds);

    /** 이 작업에서 가장 최근에 확정한 시각. 확정한 항목이 없으면 null */
    @Query("select max(i.confirmedAt) from AnalysisItem i where i.jobId = :jobId")
    Instant findLatestConfirmedAt(Long jobId);
}
