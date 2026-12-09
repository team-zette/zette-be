package com.zette.backend.domain.analysis.controller;

import com.zette.backend.domain.analysis.controller.docs.AnalysisResultControllerDocs;
import com.zette.backend.domain.analysis.dto.request.ConfirmAnalysisItemsRequest;
import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import com.zette.backend.domain.analysis.dto.response.AnalysisItemResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisResultResponse;
import com.zette.backend.domain.analysis.dto.response.ConfirmAnalysisItemsResponse;
import com.zette.backend.domain.analysis.service.AnalysisConfirmService;
import com.zette.backend.domain.analysis.service.AnalysisResultService;
import com.zette.backend.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AnalysisResultController implements AnalysisResultControllerDocs {

    private final AnalysisResultService analysisResultService;
    private final AnalysisConfirmService analysisConfirmService;

    public AnalysisResultController(
            AnalysisResultService analysisResultService, AnalysisConfirmService analysisConfirmService) {
        this.analysisResultService = analysisResultService;
        this.analysisConfirmService = analysisConfirmService;
    }

    @GetMapping("/api/analysis-jobs/{jobId}/result")
    @Override
    public AnalysisResultResponse getAnalysisResult(@LoginUser Long userId, @PathVariable long jobId) {
        return analysisResultService.getResult(userId, jobId);
    }

    @PatchMapping("/api/analysis-items/{itemId}")
    @Override
    public AnalysisItemResponse updateAnalysisItem(
            @LoginUser Long userId,
            @PathVariable long itemId,
            @RequestBody UpdateAnalysisItemRequest request) {
        return analysisResultService.updateItem(userId, itemId, request);
    }

    @PostMapping("/api/analysis-jobs/{jobId}/confirm")
    @Override
    public ConfirmAnalysisItemsResponse confirmAnalysisItems(
            @LoginUser Long userId,
            @PathVariable long jobId,
            @Valid @RequestBody ConfirmAnalysisItemsRequest request) {
        return analysisConfirmService.confirm(userId, jobId, request.itemIds());
    }
}
