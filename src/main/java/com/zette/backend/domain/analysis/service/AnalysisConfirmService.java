package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.response.ConfirmAnalysisItemsResponse;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.AnalysisItemStatus;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.entity.ConfirmationStatus;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.repository.AnalysisItemRepository;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 선택한 분석 항목을 확정한다. 확정값은 {@code { text, normalizedValue }} 모양이며 일정 생성({@code ScheduleService})과
 * 체크리스트 생성이 이 모양을 읽는다.
 *
 * <p>제외한 항목도 확정할 수 있다. 이때는 "제외로 확정"되어 확정값이 비고, 체크리스트·일정 생성에서 빠진다.
 * 다시 확정한 항목으로 이미 만든 체크리스트 항목·일정이 있으면 바로 바꾸지 않고 반영 대기 변경을 만든다
 * ({@link PendingChangeGenerator}).
 */
@Service
public class AnalysisConfirmService {

    /** 문서에서 값을 찾지 못한 상태. 사용자가 값을 입력해야 확정할 수 있다. */
    private static final Set<AnalysisItemStatus> NO_VALUE_STATUSES =
            Set.of(AnalysisItemStatus.NOT_FOUND, AnalysisItemStatus.NOT_APPLICABLE);

    private final AnalysisJobRepository jobRepository;
    private final AnalysisItemRepository itemRepository;
    private final PendingChangeGenerator pendingChangeGenerator;
    private final PendingChangeReader pendingChangeReader;
    private final JsonMapper jsonMapper;

    public AnalysisConfirmService(
            AnalysisJobRepository jobRepository,
            AnalysisItemRepository itemRepository,
            PendingChangeGenerator pendingChangeGenerator,
            PendingChangeReader pendingChangeReader,
            JsonMapper jsonMapper) {
        this.jobRepository = jobRepository;
        this.itemRepository = itemRepository;
        this.pendingChangeGenerator = pendingChangeGenerator;
        this.pendingChangeReader = pendingChangeReader;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 하나라도 확정할 수 없으면 아무것도 확정하지 않는다.
     *
     * <p>작업 행을 먼저 잠근다. 체크리스트·일정 생성도 같은 행을 먼저 잠그므로, 확정이 끝나기 전에 생성이 확정 전 값을
     * 읽어 일부 항목만 만드는 일이 없다. 잠금 순서는 작업 → 항목 → 체크리스트 항목·일정이며, 항목 수정은 작업 행을
     * 잠그지 않는다.
     *
     * @return {@code pendingChangeCount}는 이번 요청으로 생긴 것만이 아니라 이 문서의 처리 전 변경 전체 수
     */
    @Transactional
    public ConfirmAnalysisItemsResponse confirm(Long userId, long jobId, List<Long> itemIds) {
        AnalysisJob job = jobRepository.findByIdAndUserIdForUpdate(jobId, userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
        if (job.getStatus() != AnalysisJobStatus.SUCCEEDED) {
            throw new BusinessException(AnalysisErrorCode.RESULT_NOT_READY);
        }

        Set<Long> requestedIds = new LinkedHashSet<>(itemIds);
        List<AnalysisItem> items = itemRepository.findByJobIdAndIdInForUpdate(jobId, requestedIds);
        if (items.size() != requestedIds.size()) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST, "이 문서의 항목이 아닌 ID가 있습니다.");
        }
        for (AnalysisItem item : items) {
            if (!item.isExcluded()
                    && item.getEditedValue() == null
                    && NO_VALUE_STATUSES.contains(item.getItemStatus())) {
                throw new BusinessException(AnalysisErrorCode.ITEM_HAS_NO_VALUE);
            }
        }

        Instant now = Instant.now();
        for (AnalysisItem item : items) {
            boolean reconfirm = item.getConfirmationStatus() == ConfirmationStatus.NEEDS_RECONFIRM;
            String previousValue = item.getConfirmedValue();
            item.confirm(item.isExcluded() ? null : currentValue(item), now);
            if (reconfirm) {
                pendingChangeGenerator.onReconfirmed(item, previousValue, now);
            }
        }
        int pendingChangeCount = pendingChangeReader.findActivePending(jobId).size();
        return new ConfirmAnalysisItemsResponse(List.copyOf(requestedIds), pendingChangeCount);
    }

    /** 수정값이 있으면 수정값, 없으면 AI 원문과 구조화 값. */
    private String currentValue(AnalysisItem item) {
        if (item.getEditedValue() != null) {
            return item.getEditedValue();
        }
        ObjectNode value = jsonMapper.createObjectNode();
        value.put("text", item.getSourceValue());
        JsonNode normalizedValue = item.getNormalizedValue() == null
                ? value.nullNode()
                : jsonMapper.readTree(item.getNormalizedValue());
        value.set("normalizedValue", normalizedValue);
        return value.toString();
    }
}
