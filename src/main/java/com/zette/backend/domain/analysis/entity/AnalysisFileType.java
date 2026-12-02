package com.zette.backend.domain.analysis.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 업로드할 수 있는 문서 형식. HWPX는 지원 여부가 정해질 때까지 받지 않는다.
 */
public enum AnalysisFileType {

    PDF("pdf"),
    HWP("hwp"),
    DOCX("docx"),
    IMAGE("jpg", "jpeg", "png");

    private final Set<String> extensions;

    AnalysisFileType(String... extensions) {
        this.extensions = Set.of(extensions);
    }

    /** 확장자로 형식을 찾는다. 파일 내용이 확장자와 맞는지는 AI 분석 단계에서 확인한다. */
    public static Optional<AnalysisFileType> fromFileName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) {
            return Optional.empty();
        }
        String extension = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.extensions.contains(extension))
                .findFirst();
    }
}
