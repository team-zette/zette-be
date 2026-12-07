package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisItemRepository extends JpaRepository<AnalysisItem, Long> {

    List<AnalysisItem> findByJobIdOrderBySortOrderAscIdAsc(Long jobId);

    /** 항목이 속한 분석 작업의 소유자일 때만 조회한다. */
    @Query("""
            select i from AnalysisItem i, AnalysisJob j
            where i.id = :itemId and j.id = i.jobId and j.userId = :userId
            """)
    Optional<AnalysisItem> findByIdAndOwnerId(Long itemId, Long userId);
}
