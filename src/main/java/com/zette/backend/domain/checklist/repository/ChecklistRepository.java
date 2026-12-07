package com.zette.backend.domain.checklist.repository;

import com.zette.backend.domain.checklist.entity.Checklist;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChecklistRepository extends JpaRepository<Checklist, Long> {

    Optional<Checklist> findByJobId(Long jobId);

    Optional<Checklist> findByIdAndUserId(Long id, Long userId);

    Page<Checklist> findByUserId(Long userId, Pageable pageable);
}
