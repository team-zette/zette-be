package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
import com.zette.backend.domain.analysis.entity.AnalysisAttemptStatus;
import com.zette.backend.domain.analysis.entity.AnalysisFileType;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.exception.AnalysisErrorCode;
import com.zette.backend.domain.analysis.repository.AnalysisAttemptRepository;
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
    private final AnalysisAttemptRepository analysisAttemptRepository;
    private final AnalysisFileStorage analysisFileStorage;
    private final AnalysisExecutor analysisExecutor;
    private final TransactionTemplate transactionTemplate;

    public AnalysisJobService(
            AnalysisJobRepository analysisJobRepository,
            AnalysisAttemptRepository analysisAttemptRepository,
            AnalysisFileStorage analysisFileStorage,
            AnalysisExecutor analysisExecutor,
            TransactionTemplate transactionTemplate) {
        this.analysisJobRepository = analysisJobRepository;
        this.analysisAttemptRepository = analysisAttemptRepository;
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
                .map(job -> AnalysisJobResponse.from(job, job.isProcessing()
                        && analysisAttemptRepository.existsByJobIdAndStatus(jobId, AnalysisAttemptStatus.RUNNING)))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
    }

    /**
     * 분석 문서를 영구 삭제한다. 항목·시도 기록·체크리스트·일정·반영 대기 변경은 DB의 연쇄 삭제(ON DELETE CASCADE)로
     * 함께 지워지고, 익명 통계({@code analysis_stats})는 남는다.
     *
     * <p>작업 행을 먼저 잠가서 확정·체크리스트·일정 생성과 겹치지 않게 한다. 분석 중이면 결과 저장과 겹치므로 거절한다.
     */
    @Transactional
    public void deleteJob(Long userId, long jobId) {
        AnalysisJob job = analysisJobRepository.findByIdAndUserIdForUpdate(jobId, userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
        if (job.isProcessing()) {
            throw new BusinessException(AnalysisErrorCode.ANALYSIS_IN_PROGRESS);
        }
        analysisJobRepository.delete(job);
        // 원본은 분석이 끝나면 지우지만, 혹시 남은 임시 파일이 있으면 같이 지운다.
        analysisFileStorage.delete(jobId);
    }
}
