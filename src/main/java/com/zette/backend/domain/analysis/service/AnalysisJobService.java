package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalysisJobService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final AnalysisJobRepository analysisJobRepository;

    public AnalysisJobService(AnalysisJobRepository analysisJobRepository) {
        this.analysisJobRepository = analysisJobRepository;
    }

    /**
     * 검증을 통과한 문서의 분석 작업을 만든다.
     *
     * <p>TODO(AI 처리): 원본을 임시 저장하고 별도 스레드에서 AI를 호출한다. 파일 정리 경로가 함께 생기기 전까지는
     * 원본을 저장하지 않으며, 작업은 {@code PROCESSING}으로 남는다.
     */
    @Transactional
    public CreateAnalysisJobResponse createJob(Long userId, String fileName) {
        AnalysisFileType fileType = AnalysisFileType.fromFileName(fileName)
                .orElseThrow(() -> new BusinessException(AnalysisErrorCode.UNSUPPORTED_FILE_TYPE));
        AnalysisJob job = analysisJobRepository.save(AnalysisJob.accept(userId, fileName, fileType, Instant.now()));
        return CreateAnalysisJobResponse.from(job);
    }

    @Transactional(readOnly = true)
    public AnalysisJobResponse getJob(Long userId, long jobId) {
        return analysisJobRepository.findByIdAndUserId(jobId, userId)
                .map(AnalysisJobResponse::from)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
    }

    @Transactional(readOnly = true)
    public AnalysisJobListResponse getJobs(Long userId, int page, int size) {
        // 마지막 조건은 조회 시작 위치(page * size)가 int 범위를 넘는 요청을 막는다.
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
        return AnalysisJobListResponse.from(
                analysisJobRepository.findByUserId(userId, PageRequest.of(page, size, NEWEST_FIRST)));
    }
}
