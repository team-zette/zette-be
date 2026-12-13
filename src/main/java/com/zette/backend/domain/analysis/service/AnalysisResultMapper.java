package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.client.AiIntegrationErrorCode;
import com.zette.backend.domain.analysis.client.AiIntegrationException;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse.Item;
import com.zette.backend.domain.analysis.entity.AnalysisFieldType;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.entity.AnalysisItemStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI 성공 응답을 저장할 항목으로 바꾼다. JSON 키만 camelCase로 바꾸고 값은 그대로 둔다.
 *
 * <p>저장에 꼭 필요한 값만 확인한다. 스키마 전체 검증은 실제 AI 서버를 연동할 때 추가한다.
 */
@Component
public class AnalysisResultMapper {

    private final JsonMapper jsonMapper;

    public AnalysisResultMapper(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public List<AnalysisItem> toItems(long jobId, AiAnalysisResponse response, Instant now) {
        if (response.analysisResult() == null || response.analysisResult().fields() == null) {
            throw invalidResponse();
        }
        Map<String, List<Item>> fields = response.analysisResult().fields();
        List<AnalysisItem> items = new ArrayList<>();
        for (AnalysisFieldType fieldType : AnalysisFieldType.values()) {
            List<Item> aiItems = fields.get(fieldType.aiFieldName());
            if (aiItems == null || aiItems.isEmpty()) {
                throw invalidResponse();
            }
            for (int index = 0; index < aiItems.size(); index++) {
                items.add(AnalysisItem.draft(jobId, fieldType, index + 1, extract(aiItems.get(index)), now));
            }
        }
        return items;
    }

    private AnalysisItem.Extracted extract(Item item) {
        if (item == null
                || item.itemId() == null
                || item.reviewRequired() == null
                || isNull(item.sourceLocation())) {
            throw invalidResponse();
        }
        return new AnalysisItem.Extracted(
                item.itemId(),
                toItemStatus(item.itemStatus()),
                item.sourceValue(),
                item.title(),
                isNull(item.normalizedValue()) ? null : toCamelCaseKeys(item.normalizedValue()).toString(),
                item.evidenceQuote(),
                toCamelCaseKeys(item.sourceLocation()).toString(),
                item.reviewRequired(),
                jsonMapper.writeValueAsString(item.reviewReasons() == null ? List.of() : item.reviewReasons()),
                item.reviewNote());
    }

    private AnalysisItemStatus toItemStatus(String aiStatus) {
        return switch (aiStatus == null ? "" : aiStatus) {
            case "present" -> AnalysisItemStatus.PRESENT;
            case "not_found" -> AnalysisItemStatus.NOT_FOUND;
            case "insufficient_evidence" -> AnalysisItemStatus.INSUFFICIENT_EVIDENCE;
            case "not_applicable" -> AnalysisItemStatus.NOT_APPLICABLE;
            default -> throw invalidResponse();
        };
    }

    private JsonNode toCamelCaseKeys(JsonNode node) {
        if (node.isObject()) {
            ObjectNode converted = jsonMapper.createObjectNode();
            node.properties().forEach(
                    entry -> converted.set(toCamelCase(entry.getKey()), toCamelCaseKeys(entry.getValue())));
            return converted;
        }
        if (node.isArray()) {
            ArrayNode converted = jsonMapper.createArrayNode();
            node.forEach(element -> converted.add(toCamelCaseKeys(element)));
            return converted;
        }
        return node;
    }

    private String toCamelCase(String key) {
        StringBuilder result = new StringBuilder(key.length());
        boolean upperNext = false;
        for (char character : key.toCharArray()) {
            if (character == '_') {
                upperNext = true;
            } else {
                result.append(upperNext ? Character.toUpperCase(character) : character);
                upperNext = false;
            }
        }
        return result.toString();
    }

    private boolean isNull(JsonNode node) {
        return node == null || node.isNull();
    }

    private AiIntegrationException invalidResponse() {
        return new AiIntegrationException(AiIntegrationErrorCode.INVALID_RESPONSE);
    }
}
