package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AnalysisJobService {

    private final AnalysisJobRepository analysisJobRepository;
    private final AnalysisFileStorage analysisFileStorage;
    private final AnalysisExecutor analysisExecutor;
    private final TransactionTemplate transactionTemplate;

    public AnalysisJobService(
            AnalysisJobRepository analysisJobRepository,
            AnalysisFileStorage analysisFileStorage,
            AnalysisExecutor analysisExecutor,
            TransactionTemplate transactionTemplate) {
        this.analysisJobRepository = analysisJobRepository;
        this.analysisFileStorage = analysisFileStorage;
        this.analysisExecutor = analysisExecutor;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 검증을 통과한 문서의 분석 작업을 만들고 별도 스레드에서 분석을 시작한다.
     * 혼잡하면 작업을 만들지 않고 {@code 503 ANALYSIS_BUSY}로 거절한다.
     */
    public CreateAnalysisJobResponse createJob(Long userId, MultipartFile file) {
        String fileName = file.getOriginalFilename();
        AnalysisFileType fileType = AnalysisFileType.fromFileName(fileName)
                .orElseThrow(() -> new BusinessException(AnalysisErrorCode.UNSUPPORTED_FILE_TYPE));

        analysisExecutor.reserve();
        AnalysisJob job;
        try {
            job = transactionTemplate.execute(status -> {
                AnalysisJob saved = analysisJobRepository.save(
                        AnalysisJob.accept(userId, fileName, fileType, Instant.now()));
                // 파일을 저장하지 못하면 작업도 함께 취소된다.
                analysisFileStorage.save(saved.getId(), file);
                return saved;
            });
        } catch (RuntimeException exception) {
            analysisExecutor.release();
            throw exception;
        }
        // 실행 스레드가 작업을 조회할 수 있도록 커밋한 뒤에 넘긴다.
        analysisExecutor.submit(job.getId());
        return CreateAnalysisJobResponse.from(job);
    }

    @Transactional(readOnly = true)
    public AnalysisJobResponse getJob(Long userId, long jobId) {
        return analysisJobRepository.findByIdAndUserId(jobId, userId)
                .map(AnalysisJobResponse::from)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
    }
}
