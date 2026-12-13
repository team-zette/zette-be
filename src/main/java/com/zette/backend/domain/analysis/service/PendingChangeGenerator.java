package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.PendingChange;
import com.zette.backend.domain.analysis.entity.PendingChangeStatus;
import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import com.zette.backend.domain.analysis.entity.PendingChangeType;
import com.zette.backend.domain.analysis.repository.PendingChangeRepository;
import com.zette.backend.domain.checklist.entity.ChecklistItem;
import com.zette.backend.domain.checklist.repository.ChecklistItemRepository;
import com.zette.backend.domain.checklist.service.ChecklistItemName;
import com.zette.backend.domain.schedule.service.ScheduleService;
import com.zette.backend.domain.schedule.service.ScheduleSyncTarget;
import com.zette.backend.domain.schedule.service.ScheduleSyncValue;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 재확정한 항목으로 만든 체크리스트 항목·일정에 반영 대기 변경을 만든다. 확정 트랜잭션 안에서, 작업 행과 항목 행을
 * 잠근 뒤에 부른다.
 *
 * <ul>
 *   <li>제외로 확정 → 삭제(DELETE). 일정은 새 값에 확정 날짜가 없을 때도 삭제
 *   <li>이전 확정값과 새 확정값을 비교해 이름·날짜 중 실제로 바뀐 부분만 바꾼다. 안 바뀐 부분은 지금 값을 그대로 둔다
 *       (사용자가 직접 고친 값 보존)
 *   <li>같은 대상의 처리 전 변경은 지우고 새로 만든다 (대상마다 최신 1개). 앞선 변경의 바뀐 부분은 이어받는다
 *   <li>결과가 지금 값과 같으면 만들지 않는다
 * </ul>
 * 처음 확정한 항목(체크리스트·일정에 없는 항목)은 다루지 않는다. 추가(CREATE) 변경은 나중에 만든다.
 */
@Component
public class PendingChangeGenerator {

    private final PendingChangeRepository pendingChangeRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ScheduleService scheduleService;
    private final JsonMapper jsonMapper;

    public PendingChangeGenerator(
            PendingChangeRepository pendingChangeRepository,
            ChecklistItemRepository checklistItemRepository,
            ScheduleService scheduleService,
            JsonMapper jsonMapper) {
        this.pendingChangeRepository = pendingChangeRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.scheduleService = scheduleService;
        this.jsonMapper = jsonMapper;
    }

    /**
     * @param previousConfirmedValue 재확정 전 확정값. 제외로 확정돼 있었으면 null
     */
    void onReconfirmed(AnalysisItem item, String previousConfirmedValue, Instant now) {
        ConfirmedValue previous = ConfirmedValue.parse(jsonMapper, previousConfirmedValue);
        ConfirmedValue next = ConfirmedValue.parse(jsonMapper, item.getConfirmedValue());
        checklistItemRepository.findActiveBySourceItemIdForUpdate(item.getId())
                .ifPresent(target -> forChecklistItem(item, target, previous, next, now));
        scheduleService.findLinkedScheduleForUpdate(item.getId())
                .ifPresent(target -> forSchedule(item, target, previous, next, now));
    }

    private void forChecklistItem(
            AnalysisItem item, ChecklistItem target, ConfirmedValue previous, ConfirmedValue next, Instant now) {
        List<PendingChange> earlier = pendingChangeRepository.findByStatusAndTargetTypeAndChecklistItemId(
                PendingChangeStatus.PENDING, PendingChangeTargetType.CHECKLIST_ITEM, target.getId());
        String baseName = earlierAfter(earlier)
                .map(after -> jsonMapper.readTree(after).path("name").asString())
                .orElse(target.getName());
        pendingChangeRepository.deleteAll(earlier);

        String before = nameJson(target.getName());
        if (next == null) {
            save(PendingChange.forChecklistItem(
                    item.getJobId(), item.getId(), target.getId(), PendingChangeType.DELETE, before, null, now));
            return;
        }
        String newName = ChecklistItemName.of(item.getTitle(), next.text(), item.getSourceValue());
        if (newName == null) {
            return;
        }
        String previousName = previous == null
                ? null
                : ChecklistItemName.of(item.getTitle(), previous.text(), item.getSourceValue());
        String afterName = newName.equals(previousName) ? baseName : newName;
        if (afterName.equals(target.getName())) {
            return;
        }
        save(PendingChange.forChecklistItem(
                item.getJobId(), item.getId(), target.getId(), PendingChangeType.UPDATE, before,
                nameJson(afterName), now));
    }

    private void forSchedule(
            AnalysisItem item, ScheduleSyncTarget target, ConfirmedValue previous, ConfirmedValue next,
            Instant now) {
        List<PendingChange> earlier = pendingChangeRepository.findByStatusAndTargetTypeAndScheduleId(
                PendingChangeStatus.PENDING, PendingChangeTargetType.SCHEDULE, target.scheduleId());
        ScheduleSyncValue base = earlierAfter(earlier)
                .map(after -> jsonMapper.readValue(after, ScheduleSyncValue.class))
                .orElse(target.value());
        pendingChangeRepository.deleteAll(earlier);

        String before = jsonMapper.writeValueAsString(target.value());
        Optional<ScheduleSyncValue> newValue = preview(item, next);
        if (newValue.isEmpty()) {
            save(PendingChange.forSchedule(
                    item.getJobId(), item.getId(), target.scheduleId(), PendingChangeType.DELETE, before, null,
                    now));
            return;
        }
        ScheduleSyncValue latest = newValue.get();
        Optional<ScheduleSyncValue> previousValue = preview(item, previous);
        boolean nameChanged = previousValue.map(value -> !value.name().equals(latest.name())).orElse(true);
        boolean datesChanged = previousValue.map(value -> !value.sameDates(latest)).orElse(true);
        ScheduleSyncValue after = (datesChanged ? latest : base).withName(nameChanged ? latest.name() : base.name());
        if (after.equals(target.value())) {
            return;
        }
        save(PendingChange.forSchedule(
                item.getJobId(), item.getId(), target.scheduleId(), PendingChangeType.UPDATE, before,
                jsonMapper.writeValueAsString(after), now));
    }

    /** 확정값으로 만들 일정. 확정값이 없거나(제외) 확정 날짜가 없으면 empty. */
    private Optional<ScheduleSyncValue> preview(AnalysisItem item, ConfirmedValue value) {
        if (value == null) {
            return Optional.empty();
        }
        return scheduleService.previewFromConfirmedValue(
                item.getFieldType().name(), item.getTitle(), item.getSourceValue(), value.text(), value.dateType(),
                value.startIso(), value.endIso());
    }

    /** 앞선 처리 전 변경이 수정(UPDATE)이면 그 변경 후 값. */
    private static Optional<String> earlierAfter(List<PendingChange> earlier) {
        return earlier.stream()
                .filter(change -> change.getChangeType() == PendingChangeType.UPDATE)
                .map(PendingChange::getAfterValue)
                .reduce((first, second) -> second);
    }

    private String nameJson(String name) {
        return jsonMapper.writeValueAsString(Map.of("name", name));
    }

    private void save(PendingChange change) {
        pendingChangeRepository.save(change);
    }
}
