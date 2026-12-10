package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.request.ResolvePendingChangesRequest;
import com.zette.backend.domain.analysis.dto.response.PendingChangeListResponse;
import com.zette.backend.domain.analysis.entity.PendingChange;
import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import com.zette.backend.domain.analysis.entity.PendingChangeType;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.analysis.repository.PendingChangeRepository;
import com.zette.backend.domain.checklist.repository.ChecklistItemRepository;
import com.zette.backend.domain.schedule.service.ScheduleService;
import com.zette.backend.domain.schedule.service.ScheduleSyncValue;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 반영 대기 변경 조회와 반영·무시. 반영은 체크리스트 항목과 일정을 한 트랜잭션에서 바꾸며, 하나라도 실패하면 모두
 * 되돌린다.
 */
@Service
public class PendingChangeService {

    private final AnalysisJobRepository jobRepository;
    private final PendingChangeRepository pendingChangeRepository;
    private final PendingChangeReader pendingChangeReader;
    private final ChecklistItemRepository checklistItemRepository;
    private final ScheduleService scheduleService;
    private final JsonMapper jsonMapper;

    public PendingChangeService(
            AnalysisJobRepository jobRepository,
            PendingChangeRepository pendingChangeRepository,
            PendingChangeReader pendingChangeReader,
            ChecklistItemRepository checklistItemRepository,
            ScheduleService scheduleService,
            JsonMapper jsonMapper) {
        this.jobRepository = jobRepository;
        this.pendingChangeRepository = pendingChangeRepository;
        this.pendingChangeReader = pendingChangeReader;
        this.checklistItemRepository = checklistItemRepository;
        this.scheduleService = scheduleService;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(readOnly = true)
    public PendingChangeListResponse getPendingChanges(Long userId, long jobId) {
        if (jobRepository.findByIdAndUserId(jobId, userId).isEmpty()) {
            throw notFoundJob();
        }
        return toResponse(pendingChangeReader.findActivePending(jobId));
    }

    /**
     * 반영할 변경은 대상에 덮어쓰고, 무시할 변경은 상태만 바꾼다. 이미 처리한 변경 ID는 건너뛴다 (두 번 눌러도 안전).
     * 대상이 그사이 삭제됐으면 반영하지 않고 무시로 처리한다.
     *
     * <p>작업 행을 먼저 잠근다. 확정(변경 생성)·문서 삭제도 같은 행을 먼저 잠그므로 서로 겹치지 않는다.
     *
     * @return 처리 후 남은 변경
     */
    @Transactional
    public PendingChangeListResponse resolve(Long userId, long jobId, ResolvePendingChangesRequest request) {
        if (jobRepository.findByIdAndUserIdForUpdate(jobId, userId).isEmpty()) {
            throw notFoundJob();
        }
        Set<Long> applyIds = new LinkedHashSet<>(request.applyChangeIds());
        Set<Long> discardIds = new LinkedHashSet<>(request.discardChangeIds());
        if (applyIds.isEmpty() && discardIds.isEmpty()) {
            throw invalidRequest("반영하거나 무시할 변경 ID를 보내 주세요.");
        }
        if (applyIds.stream().anyMatch(discardIds::contains)) {
            throw invalidRequest("같은 변경을 반영과 무시에 함께 보낼 수 없습니다.");
        }
        Set<Long> allIds = new HashSet<>(applyIds);
        allIds.addAll(discardIds);
        List<PendingChange> changes = pendingChangeRepository.findByJobIdAndIdIn(jobId, allIds);
        if (changes.size() != allIds.size()) {
            throw invalidRequest("이 문서의 변경이 아닌 ID가 있습니다.");
        }

        Instant now = Instant.now();
        changes.stream()
                .filter(PendingChange::isPending)
                .sorted(Comparator.comparing(PendingChange::getId))
                .forEach(change -> {
                    if (applyIds.contains(change.getId())) {
                        apply(change, now);
                    } else {
                        change.discard(now);
                    }
                });
        return toResponse(pendingChangeReader.findActivePending(jobId));
    }

    private void apply(PendingChange change, Instant now) {
        boolean applied = change.getTargetType() == PendingChangeTargetType.CHECKLIST_ITEM
                ? applyToChecklistItem(change, now)
                : applyToSchedule(change);
        if (applied) {
            change.apply(now);
        } else {
            change.discard(now);
        }
    }

    /** 이름만 덮어쓰고 완료 체크는 유지한다. */
    private boolean applyToChecklistItem(PendingChange change, Instant now) {
        return checklistItemRepository.findActiveByIdForUpdate(change.getTargetId())
                .map(item -> {
                    if (change.getChangeType() == PendingChangeType.DELETE) {
                        item.delete(now);
                    } else {
                        item.update(jsonMapper.readTree(change.getAfterValue()).path("name").asString(), null, now);
                    }
                    return true;
                })
                .orElse(false);
    }

    private boolean applyToSchedule(PendingChange change) {
        long scheduleId = change.getTargetId();
        if (scheduleService.findActiveScheduleForUpdate(scheduleId).isEmpty()) {
            return false;
        }
        if (change.getChangeType() == PendingChangeType.DELETE) {
            scheduleService.deleteForSync(scheduleId);
        } else {
            scheduleService.overwriteForSync(
                    scheduleId, jsonMapper.readValue(change.getAfterValue(), ScheduleSyncValue.class));
        }
        return true;
    }

    private PendingChangeListResponse toResponse(List<PendingChange> changes) {
        return new PendingChangeListResponse(changes.stream()
                .map(change -> new PendingChangeListResponse.Item(
                        change.getId(),
                        change.getSourceItemId(),
                        change.getTargetType(),
                        change.getTargetId(),
                        change.getChangeType(),
                        readJson(change.getBeforeValue()),
                        readJson(change.getAfterValue())))
                .toList());
    }

    private JsonNode readJson(String json) {
        return json == null ? null : jsonMapper.readTree(json);
    }

    private static BusinessException notFoundJob() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다.");
    }

    private static BusinessException invalidRequest(String message) {
        return new BusinessException(CommonErrorCode.INVALID_REQUEST, message);
    }
}
