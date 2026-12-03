package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisStat;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnalysisStatRepository extends JpaRepository<AnalysisStat, Long> {
}
