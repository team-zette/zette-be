package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import com.zette.backend.domain.analysis.dto.response.AnalysisItemResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisResultResponse;
import com.zette.backend.domain.analysis.entity.AnalysisFieldType;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.repository.AnalysisItemRepository;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 분석 결과 조회와 항목 수정·제외. 확정은 {@link AnalysisConfirmService}에서 한다. */
@Service
public class AnalysisResultService {

    private static final Set<String> EDITED_VALUE_KEYS = Set.of("text", "normalizedValue");

    private final AnalysisJobRepository jobRepository;
    private final AnalysisItemRepository itemRepository;
    private final JsonMapper jsonMapper;

    public AnalysisResultService(
            AnalysisJobRepository jobRepository, AnalysisItemRepository itemRepository, JsonMapper jsonMapper) {
        this.jobRepository = jobRepository;
        this.itemRepository = itemRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(readOnly = true)
    public AnalysisResultResponse getResult(Long userId, long jobId) {
        AnalysisJob job = jobRepository.findByIdAndUserId(jobId, userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
        if (job.getStatus() != AnalysisJobStatus.SUCCEEDED) {
            throw new BusinessException(AnalysisErrorCode.RESULT_NOT_READY);
        }

        Map<AnalysisFieldType, List<AnalysisItemResponse>> itemsByField = new EnumMap<>(AnalysisFieldType.class);
        for (AnalysisItem item : itemRepository.findByJobIdOrderBySortOrderAscIdAsc(jobId)) {
            itemsByField.computeIfAbsent(item.getFieldType(), fieldType -> new ArrayList<>())
                    .add(AnalysisItemResponse.from(item, jsonMapper));
        }
        return new AnalysisResultResponse(job.getId(), job.getFileName(), AnalysisResultResponse.Fields.of(itemsByField));
    }

    /**
     * 보낸 값만 바꾼다. 값이 실제로 바뀐 경우에만 저장하며, 확정된 항목은 재확정이 필요한 상태가 된다.
     */
    @Transactional
    public AnalysisItemResponse updateItem(Long userId, long itemId, UpdateAnalysisItemRequest request) {
        if (!request.editedValueSent() && !request.excludedSent()) {
            throw invalidRequest("수정할 값(editedValue, excluded)을 보내 주세요.");
        }
        JsonNode requestedEditedValue = request.editedValueSent() ? toEditedValue(request.getEditedValue()) : null;
        Boolean requestedExcluded = request.excludedSent() ? toExcluded(request.getExcluded()) : null;

        AnalysisItem item = itemRepository.findByIdAndOwnerIdForUpdate(itemId, userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 항목을 찾을 수 없습니다."));

        JsonNode currentEditedValue = readJson(item.getEditedValue());
        JsonNode editedValue = request.editedValueSent() ? requestedEditedValue : currentEditedValue;
        boolean excluded = requestedExcluded != null ? requestedExcluded : item.isExcluded();
        // 저장된 JSON은 MySQL이 키 순서를 바꾸므로 문자열이 아니라 JSON 값으로 비교한다.
        if (!Objects.equals(currentEditedValue, editedValue) || excluded != item.isExcluded()) {
            item.review(editedValue == null ? null : editedValue.toString(), excluded, Instant.now());
        }
        return AnalysisItemResponse.from(item, jsonMapper);
    }

    /** @return 저장할 {@code { text, normalizedValue }}. 수정 취소면 null */
    private JsonNode toEditedValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isObject() || !EDITED_VALUE_KEYS.containsAll(value.propertyNames())) {
            throw invalidRequest("editedValue는 { text, normalizedValue } 형식이어야 합니다.");
        }
        JsonNode text = value.get("text");
        if (text == null || !text.isString() || text.asString().isBlank()) {
            throw invalidRequest("editedValue.text를 입력해 주세요.");
        }
        JsonNode normalizedValue = value.get("normalizedValue");
        if (normalizedValue != null && !normalizedValue.isNull() && !normalizedValue.isObject()) {
            throw invalidRequest("editedValue.normalizedValue는 객체 또는 null이어야 합니다.");
        }

        ObjectNode editedValue = jsonMapper.createObjectNode();
        editedValue.put("text", text.asString().strip());
        editedValue.set("normalizedValue", normalizedValue == null ? editedValue.nullNode() : normalizedValue);
        return editedValue;
    }

    private boolean toExcluded(JsonNode value) {
        if (value == null || !value.isBoolean()) {
            throw invalidRequest("excluded는 true 또는 false여야 합니다.");
        }
        return value.booleanValue();
    }

    private JsonNode readJson(String json) {
        if (json == null) {
            return null;
        }
        JsonNode node = jsonMapper.readTree(json);
        return node.isNull() ? null : node;
    }

    private BusinessException invalidRequest(String message) {
        return new BusinessException(CommonErrorCode.INVALID_REQUEST, message);
    }
}
