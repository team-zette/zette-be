package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.AnalysisAttempt;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnalysisAttemptRepository extends JpaRepository<AnalysisAttempt, Long> {

    Optional<AnalysisAttempt> findTopByJobIdOrderByAttemptNoDesc(Long jobId);
}
