package com.zette.backend.domain.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChecklistItemNameTest {

    @Test
    void confirmedTextComesFirst() {
        assertThat(ChecklistItemName.of(" 주민등록등본 ", "등본")).isEqualTo("주민등록등본");
    }

    @Test
    void aiTitleIsUsedWhenConfirmedTextWasNotEdited() {
        assertThat(ChecklistItemName.of("신청 기간", "등본", "등본")).isEqualTo("신청 기간");
    }

    @Test
    void editedConfirmedTextIsUsedBeforeAiTitle() {
        assertThat(ChecklistItemName.of("신청 기간", "수정한 일정", "등본")).isEqualTo("수정한 일정");
    }

    @Test
    void sourceValueIsUsedWhenTextIsBlank() {
        assertThat(ChecklistItemName.of(" ", " 등본 ")).isEqualTo("등본");
        assertThat(ChecklistItemName.of(null, "등본")).isEqualTo("등본");
    }

    @Test
    void noNameWhenBothAreBlank() {
        assertThat(ChecklistItemName.of(null, " ")).isNull();
    }

    @Test
    void longNameIsCutBy255Characters() {
        String name = ChecklistItemName.of("😀".repeat(256), null);

        assertThat(name.codePointCount(0, name.length())).isEqualTo(255);
    }
}
