package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;

/**
 * 분석 중({@code PROCESSING})인 문서의 단계. 분석은 동시 실행 수가 정해져 있어 순서를 기다릴 수 있다.
 * 실행 스레드가 작업을 꺼내 시작하면 실행 중(RUNNING)인 시도 기록이 생긴다.
 */
public enum AnalysisProcessingStage {
    /** 순서를 기다리는 중 (실행 중인 시도 없음) */
    QUEUED,
    /** AI 분석 중 (실행 중인 시도 있음) */
    ANALYZING;

    /** 분석 중이 아니면 null. */
    public static AnalysisProcessingStage of(AnalysisJob job, boolean hasRunningAttempt) {
        if (job.getStatus() != AnalysisJobStatus.PROCESSING) {
            return null;
        }
        return hasRunningAttempt ? ANALYZING : QUEUED;
    }
}
