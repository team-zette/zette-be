package com.zette.backend.domain.analysis.client;

import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import java.nio.file.Path;

public interface AiAnalysisClient {

    /**
     * 문서를 분석한다. 실패 JSON({@code status: failure})도 정상 응답으로 돌려준다.
     *
     * <p>구현체는 {@code request.deadlineAt()}을 넘겨 기다리지 않아야 한다. 넘기면 실행 스레드가 계속 묶인다.
     *
     * @throws AiIntegrationException 응답을 받지 못했거나 읽을 수 없을 때
     */
    AiAnalysisResponse analyze(AiAnalysisRequest request, Path file);
}
