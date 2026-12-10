package com.zette.backend.domain.checklist.repository;

import com.zette.backend.domain.checklist.entity.ChecklistItem;
import java.util.Collection;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, Long> {

    /** 삭제하지 않은 항목을 정렬 순서대로. 원본 분석 항목의 종류를 함께 읽는다. */
    @Query("""
            select new com.zette.backend.domain.checklist.repository.ChecklistItemView(
                c.id, c.sourceItemId, a.fieldType, c.name, c.completed)
            from ChecklistItem c, com.zette.backend.domain.analysis.entity.AnalysisItem a
            where a.id = c.sourceItemId and c.checklistId = :checklistId and c.deletedAt is null
            order by c.sortOrder, c.id
            """)
    List<ChecklistItemView> findViewsByChecklistId(Long checklistId);

    /** 삭제하지 않은 항목 1개. */
    @Query("""
            select new com.zette.backend.domain.checklist.repository.ChecklistItemView(
                c.id, c.sourceItemId, a.fieldType, c.name, c.completed)
            from ChecklistItem c, com.zette.backend.domain.analysis.entity.AnalysisItem a
            where a.id = c.sourceItemId and c.id = :itemId and c.deletedAt is null
            """)
    Optional<ChecklistItemView> findViewById(Long itemId);

    /**
     * 삭제하지 않았고, 체크리스트의 소유자일 때만 조회한다. 같은 항목을 동시에 바꿔도 앞선 변경이 덮어써지지 않도록
     * 항목 행을 잠근다. 체크리스트 행은 서브쿼리로 확인하므로 잠기지 않는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from ChecklistItem c
            where c.id = :itemId
              and c.deletedAt is null
              and exists (select 1 from Checklist l where l.id = c.checklistId and l.userId = :userId)
            """)
    Optional<ChecklistItem> findActiveByIdAndOwnerIdForUpdate(Long itemId, Long userId);

    /** 분석 항목으로 만든 삭제되지 않은 항목. 반영 대기 변경을 만들 때 대상 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ChecklistItem c where c.sourceItemId = :sourceItemId and c.deletedAt is null")
    Optional<ChecklistItem> findActiveBySourceItemIdForUpdate(Long sourceItemId);

    /** 반영할 때 대상 행을 잠근다. 소유자 확인은 호출하는 쪽에서 끝낸 상태다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ChecklistItem c where c.id = :itemId and c.deletedAt is null")
    Optional<ChecklistItem> findActiveByIdForUpdate(Long itemId);

    /** 주어진 ID 중 삭제되지 않은 항목 ID. */
    @Query("select c.id from ChecklistItem c where c.id in :itemIds and c.deletedAt is null")
    List<Long> findActiveIds(Collection<Long> itemIds);

    /** 체크리스트별 항목 수. 항목이 모두 삭제된 체크리스트는 결과에 없다. */
    @Query("""
            select new com.zette.backend.domain.checklist.repository.ChecklistItemCounts(
                c.checklistId, count(c), sum(case when c.completed = true then 1L else 0L end))
            from ChecklistItem c
            where c.checklistId in :checklistIds and c.deletedAt is null
            group by c.checklistId
            """)
    List<ChecklistItemCounts> countByChecklistIds(Collection<Long> checklistIds);
}
