package com.zette.backend.domain.analysis.repository;

import com.zette.backend.domain.analysis.entity.PendingChange;
import com.zette.backend.domain.analysis.entity.PendingChangeStatus;
import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** 반영 대기 변경. 쓰기와 반영은 작업 행을 먼저 잠근 상태에서만 한다. */
public interface PendingChangeRepository extends JpaRepository<PendingChange, Long> {

    List<PendingChange> findByJobIdAndStatusOrderById(Long jobId, PendingChangeStatus status);

    List<PendingChange> findByJobIdAndIdIn(Long jobId, Collection<Long> ids);

    List<PendingChange> findByStatusAndTargetTypeAndChecklistItemId(
            PendingChangeStatus status, PendingChangeTargetType targetType, Long checklistItemId);

    List<PendingChange> findByStatusAndTargetTypeAndScheduleId(
            PendingChangeStatus status, PendingChangeTargetType targetType, Long scheduleId);
}
