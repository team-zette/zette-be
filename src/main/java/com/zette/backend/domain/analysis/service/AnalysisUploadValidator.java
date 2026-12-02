package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/**
 * 업로드 요청에서 {@code file} 파트 1개를 꺼내고 검증한다.
 * 크기(25MB)는 {@code spring.servlet.multipart} 설정이 먼저 막는다.
 */
@Component
public class AnalysisUploadValidator {

    private static final String FILE_PART = "file";
    private static final int MAX_FILE_NAME_LENGTH = 255;

    public MultipartFile validate(MultipartHttpServletRequest request) {
        List<MultipartFile> files = request.getMultiFileMap().values().stream()
                .flatMap(Collection::stream)
                .toList();
        if (files.size() > 1) {
            throw new BusinessException(AnalysisErrorCode.MULTIPLE_FILES_NOT_ALLOWED);
        }

        MultipartFile file = request.getFile(FILE_PART);
        if (file == null) {
            // filename이 없는 파트는 파일이 아니라 일반 폼 값으로 들어온다.
            throw new BusinessException(request.getParameter(FILE_PART) != null
                    ? AnalysisErrorCode.FILENAME_REQUIRED
                    : AnalysisErrorCode.FILE_REQUIRED);
        }
        // 파일을 고르지 않은 브라우저 폼은 이름과 내용이 모두 빈 파트를 보낸다.
        if (file.isEmpty()) {
            throw new BusinessException(AnalysisErrorCode.FILE_REQUIRED);
        }

        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.isBlank()) {
            throw new BusinessException(AnalysisErrorCode.FILENAME_REQUIRED);
        }
        if (fileName.length() > MAX_FILE_NAME_LENGTH) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST, "파일 이름은 255자 이하여야 합니다.");
        }
        if (AnalysisFileType.fromFileName(fileName).isEmpty()) {
            throw new BusinessException(AnalysisErrorCode.UNSUPPORTED_FILE_TYPE);
        }
        return file;
    }
}
