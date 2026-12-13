package com.zette.backend.domain.checklist.service;

/** 분석 항목으로 체크리스트 항목 이름을 만드는 규칙. 생성과 반영 대기 변경이 같은 규칙을 쓴다. */
public final class ChecklistItemName {

    private static final int MAX_LENGTH = 255;

    private ChecklistItemName() {
    }

    /** 사용자 수정값, AI 제목, 확정값의 text, AI 원문 순서로 선택한다. 255자를 넘으면 자른다. */
    public static String of(String title, String confirmedText, String sourceValue) {
        boolean edited = confirmedText != null && !confirmedText.isBlank()
                && !confirmedText.equals(sourceValue);
        String name = edited ? confirmedText.strip() : firstNonBlank(title, confirmedText, sourceValue);
        return truncate(name);
    }

    /** AI 제목이 없는 레거시 항목용. */
    public static String of(String confirmedText, String sourceValue) {
        return of(null, confirmedText, sourceValue);
    }

    private static String truncate(String name) {
        if (name == null || name.codePointCount(0, name.length()) <= MAX_LENGTH) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, MAX_LENGTH));
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }
}
