package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.entity.PendingChange;
import com.zette.backend.domain.analysis.entity.PendingChangeStatus;
import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import com.zette.backend.domain.analysis.repository.PendingChangeRepository;
import com.zette.backend.domain.checklist.repository.ChecklistItemRepository;
import com.zette.backend.domain.schedule.service.ScheduleService;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 처리 전 반영 대기 변경 읽기. 확정 응답의 수와 조회 API가 같은 기준을 쓴다. */
@Component
public class PendingChangeReader {

    private final PendingChangeRepository pendingChangeRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ScheduleService scheduleService;

    public PendingChangeReader(
            PendingChangeRepository pendingChangeRepository,
            ChecklistItemRepository checklistItemRepository,
            ScheduleService scheduleService) {
        this.pendingChangeRepository = pendingChangeRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.scheduleService = scheduleService;
    }

    /** 처리 전 변경 중 대상이 아직 남아 있는 것 (변경 ID 순). 사용자가 대상을 직접 지운 변경은 빠진다. */
    List<PendingChange> findActivePending(long jobId) {
        List<PendingChange> pending =
                pendingChangeRepository.findByJobIdAndStatusOrderById(jobId, PendingChangeStatus.PENDING);
        Set<Long> activeChecklistItemIds = new HashSet<>(checklistItemRepository.findActiveIds(
                targetIds(pending, PendingChangeTargetType.CHECKLIST_ITEM)));
        Set<Long> activeScheduleIds =
                scheduleService.findActiveScheduleIds(targetIds(pending, PendingChangeTargetType.SCHEDULE));
        return pending.stream()
                .filter(change -> change.getTargetType() == PendingChangeTargetType.CHECKLIST_ITEM
                        ? activeChecklistItemIds.contains(change.getTargetId())
                        : activeScheduleIds.contains(change.getTargetId()))
                .toList();
    }

    private static List<Long> targetIds(List<PendingChange> changes, PendingChangeTargetType targetType) {
        return changes.stream()
                .filter(change -> change.getTargetType() == targetType)
                .map(PendingChange::getTargetId)
                .toList();
    }
}
