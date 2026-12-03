package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnalysisJobRepository extends JpaRepository<AnalysisJob, Long> {

    Optional<AnalysisJob> findByIdAndUserId(Long id, Long userId);

    Page<AnalysisJob> findByUserId(Long userId, Pageable pageable);
}
