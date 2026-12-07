package com.zette.backend.domain.checklist.repository;

import com.zette.backend.domain.checklist.entity.ChecklistItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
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
