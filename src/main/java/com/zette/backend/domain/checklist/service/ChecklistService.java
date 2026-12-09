package com.zette.backend.domain.checklist.service;

import com.zette.backend.domain.analysis.service.AnalysisDeadlineFinder;
import com.zette.backend.domain.analysis.service.AnalysisDeadline;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.repository.AnalysisItemRepository;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.checklist.dto.request.UpdateChecklistItemRequest;
import com.zette.backend.domain.checklist.dto.response.ChecklistItemResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistListResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistResponse;
import com.zette.backend.domain.checklist.entity.Checklist;
import com.zette.backend.domain.checklist.entity.ChecklistItem;
import com.zette.backend.domain.checklist.exception.ChecklistErrorCode;
import com.zette.backend.domain.checklist.repository.ChecklistItemCounts;
import com.zette.backend.domain.checklist.repository.ChecklistItemRepository;
import com.zette.backend.domain.checklist.repository.ChecklistRepository;
import com.zette.backend.domain.checklist.repository.ChecklistSourceRepository;
import com.zette.backend.domain.checklist.repository.ChecklistSourceRepository.SourceItem;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class ChecklistService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_NAME_LENGTH = 255;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final ChecklistRepository checklistRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ChecklistSourceRepository sourceRepository;
    private final AnalysisItemRepository analysisItemRepository;
    private final AnalysisJobRepository analysisJobRepository;
    private final AnalysisDeadlineFinder deadlineFinder;

    public ChecklistService(
            ChecklistRepository checklistRepository,
            ChecklistItemRepository checklistItemRepository,
            ChecklistSourceRepository sourceRepository,
            AnalysisItemRepository analysisItemRepository,
            AnalysisJobRepository analysisJobRepository,
            AnalysisDeadlineFinder deadlineFinder) {
        this.checklistRepository = checklistRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.sourceRepository = sourceRepository;
        this.analysisItemRepository = analysisItemRepository;
        this.analysisJobRepository = analysisJobRepository;
        this.deadlineFinder = deadlineFinder;
    }

    /**
     * 확정한 서류·할 일 항목으로 체크리스트를 만든다. 이미 있으면 새로 확정한 항목이 있어도 그대로 돌려준다.
     */
    @Transactional
    public ChecklistCreation create(Long userId, long jobId) {
        String fileName = sourceRepository.lockOwnedJob(userId, jobId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
        var existing = checklistRepository.findByJobId(jobId);
        if (existing.isPresent()) {
            return new ChecklistCreation(toResponse(existing.get()), false);
        }

        List<NamedSource> sources = new ArrayList<>();
        for (SourceItem item : sourceRepository.findConfirmedItems(jobId)) {
            String name = nameOf(item);
            if (name != null) {
                sources.add(new NamedSource(item.id(), name));
            }
        }
        if (sources.isEmpty()) {
            throw new BusinessException(ChecklistErrorCode.NO_CONFIRMED_ITEMS);
        }

        Instant now = Instant.now();
        Checklist checklist = checklistRepository.save(Checklist.create(userId, jobId, fileName, now));
        List<ChecklistItem> items = new ArrayList<>();
        for (int index = 0; index < sources.size(); index++) {
            NamedSource source = sources.get(index);
            items.add(ChecklistItem.create(checklist.getId(), source.itemId(), source.name(), index + 1, now));
        }
        checklistItemRepository.saveAll(items);
        checklistItemRepository.flush();
        return new ChecklistCreation(toResponse(checklist), true);
    }

    @Transactional(readOnly = true)
    public ChecklistResponse getChecklist(Long userId, long checklistId) {
        Checklist checklist = checklistRepository.findByIdAndUserId(checklistId, userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "체크리스트를 찾을 수 없습니다."));
        return toResponse(checklist);
    }

    @Transactional(readOnly = true)
    public ChecklistListResponse getChecklists(Long userId, int page, int size) {
        // 마지막 조건은 조회 시작 위치(page * size)가 int 범위를 넘는 요청을 막는다.
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
        Page<Checklist> checklists = checklistRepository.findByUserId(userId, PageRequest.of(page, size, NEWEST_FIRST));
        Map<Long, ChecklistItemCounts> counts = checklists.isEmpty()
                ? Map.of()
                : checklistItemRepository.countByChecklistIds(checklists.map(Checklist::getId).toList()).stream()
                        .collect(Collectors.toMap(ChecklistItemCounts::checklistId, Function.identity()));
        // 제목·파일명은 분석 작업 기준 (문서 목록과 같게). 체크리스트는 작업이 지워지면 같이 지워져서 항상 있다.
        Map<Long, AnalysisJob> jobs = analysisJobRepository.findAllById(checklists.map(Checklist::getJobId).toList())
                .stream()
                .collect(Collectors.toMap(AnalysisJob::getId, Function.identity()));
        Map<Long, AnalysisDeadline> deadlines = checklists.isEmpty()
                ? Map.of()
                : deadlineFinder.findNearestByJob(userId, Instant.now());
        List<ChecklistListResponse.Item> items = checklists.stream()
                .map(checklist -> {
                    ChecklistItemCounts count = counts.get(checklist.getId());
                    return ChecklistListResponse.Item.of(
                            checklist,
                            jobs.get(checklist.getJobId()),
                            count == null ? 0 : count.totalCount(),
                            count == null ? 0 : count.completedCount(),
                            deadlines.get(checklist.getJobId()));
                })
                .toList();
        return new ChecklistListResponse(items, page, size, checklists.getTotalElements());
    }

    /** 보낸 값만 바꾼다. 값이 같으면 저장하지 않는다. */
    @Transactional
    public ChecklistItemResponse updateItem(Long userId, long itemId, UpdateChecklistItemRequest request) {
        if (!request.nameSent() && !request.completedSent()) {
            throw invalidRequest("변경할 name 또는 completed를 보내 주세요.");
        }
        String name = request.nameSent() ? parseName(request.getName()) : null;
        Boolean completed = request.completedSent() ? parseCompleted(request.getCompleted()) : null;

        ChecklistItem item = findOwnedItemForUpdate(userId, itemId);
        item.update(name, completed, Instant.now());
        checklistItemRepository.flush();
        return checklistItemRepository.findViewById(item.getId())
                .map(ChecklistItemResponse::from)
                .orElseThrow(ChecklistService::notFoundItem);
    }

    /** 행은 남기고 삭제 시각만 기록한다. 이미 삭제한 항목은 찾을 수 없는 것으로 본다. */
    @Transactional
    public void deleteItem(Long userId, long itemId) {
        findOwnedItemForUpdate(userId, itemId).delete(Instant.now());
    }

    private ChecklistItem findOwnedItemForUpdate(Long userId, long itemId) {
        return checklistItemRepository.findActiveByIdAndOwnerIdForUpdate(itemId, userId)
                .orElseThrow(ChecklistService::notFoundItem);
    }

    private static String parseName(JsonNode value) {
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw invalidRequest("name은 1자 이상 255자 이하의 문자열이어야 합니다.");
        }
        String name = value.asString().strip();
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            throw invalidRequest("name은 1자 이상 255자 이하의 문자열이어야 합니다.");
        }
        return name;
    }

    private static boolean parseCompleted(JsonNode value) {
        if (value == null || !value.isBoolean()) {
            throw invalidRequest("completed는 true 또는 false여야 합니다.");
        }
        return value.booleanValue();
    }

    private static BusinessException invalidRequest(String message) {
        return new BusinessException(CommonErrorCode.INVALID_REQUEST, message);
    }

    private static BusinessException notFoundItem() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "체크리스트 항목을 찾을 수 없습니다.");
    }

    private ChecklistResponse toResponse(Checklist checklist) {
        AnalysisJob job = analysisJobRepository.findById(checklist.getJobId())
                .orElseThrow(() -> new IllegalStateException("체크리스트의 분석 작업이 없습니다. jobId=" + checklist.getJobId()));
        return ChecklistResponse.of(
                checklist,
                job,
                checklistItemRepository.findViewsByChecklistId(checklist.getId()).stream()
                        .map(ChecklistItemResponse::from)
                        .toList(),
                deadlineFinder.findNearestByJob(checklist.getUserId(), Instant.now()).get(checklist.getJobId()),
                analysisItemRepository.findLatestConfirmedAt(checklist.getJobId()));
    }

    /** 확정값의 text, 없으면 AI 원문. 둘 다 비어 있으면 만들지 않는다. 255자를 넘으면 자른다. */
    private static String nameOf(SourceItem item) {
        String name = firstNonBlank(item.confirmedText(), item.sourceValue());
        if (name == null) {
            return null;
        }
        if (name.codePointCount(0, name.length()) <= MAX_NAME_LENGTH) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, MAX_NAME_LENGTH));
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.strip();
        }
        return second != null && !second.isBlank() ? second.strip() : null;
    }

    private record NamedSource(long itemId, String name) {
    }

    /** @param created 이번 요청으로 새로 만들었으면 true */
    public record ChecklistCreation(ChecklistResponse checklist, boolean created) {
    }
}
