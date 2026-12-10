package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisStat;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnalysisStatRepository extends JpaRepository<AnalysisStat, Long> {

    List<AnalysisStat> findAllByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            Instant from, Instant to);
}
