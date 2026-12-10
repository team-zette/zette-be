package com.zette.backend.domain.analysis.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 확정값 {@code { text, normalizedValue: { dateType, startIso, endIso } }}에서 반영 대기 변경에 필요한 부분.
 * 일정 생성처럼 예전 모양(날짜 필드가 최상위)도 읽는다.
 */
record ConfirmedValue(String text, String dateType, String startIso, String endIso) {

    /** 확정값이 없으면(제외로 확정) null. */
    static ConfirmedValue parse(JsonMapper jsonMapper, String json) {
        if (json == null) {
            return null;
        }
        JsonNode root = jsonMapper.readTree(json);
        JsonNode normalized = root.path("normalizedValue");
        return new ConfirmedValue(
                string(root, "text"),
                firstString(normalized, root, "dateType"),
                firstString(normalized, root, "startIso"),
                firstString(normalized, root, "endIso"));
    }

    private static String firstString(JsonNode first, JsonNode second, String field) {
        String value = string(first, field);
        return value != null ? value : string(second, field);
    }

    private static String string(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.asString() : null;
    }
}
