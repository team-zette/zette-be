package com.zette.backend.domain.checklist.service;

/** 분석 항목으로 체크리스트 항목 이름을 만드는 규칙. 생성과 반영 대기 변경이 같은 규칙을 쓴다. */
public final class ChecklistItemName {

    private static final int MAX_LENGTH = 255;

    private ChecklistItemName() {
    }

    /** 확정값의 text, 없으면 AI 원문. 둘 다 비어 있으면 null. 255자를 넘으면 자른다. */
    public static String of(String confirmedText, String sourceValue) {
        String name = firstNonBlank(confirmedText, sourceValue);
        if (name == null || name.codePointCount(0, name.length()) <= MAX_LENGTH) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, MAX_LENGTH));
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.strip();
        }
        return second != null && !second.isBlank() ? second.strip() : null;
    }
}
