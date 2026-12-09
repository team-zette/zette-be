package com.zette.backend.domain.analysis.controller;

import com.zette.backend.domain.analysis.controller.docs.AnalysisJobControllerDocs;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
import com.zette.backend.domain.analysis.service.AnalysisJobListFilter;
import com.zette.backend.domain.analysis.service.AnalysisJobListService;
import com.zette.backend.domain.analysis.service.AnalysisJobService;
import com.zette.backend.domain.analysis.service.AnalysisUploadValidator;
import com.zette.backend.global.security.LoginUser;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@RestController
@RequestMapping("/api/analysis-jobs")
public class AnalysisJobController implements AnalysisJobControllerDocs {

    private final AnalysisJobService analysisJobService;
    private final AnalysisJobListService analysisJobListService;
    private final AnalysisUploadValidator analysisUploadValidator;

    public AnalysisJobController(
            AnalysisJobService analysisJobService,
            AnalysisJobListService analysisJobListService,
            AnalysisUploadValidator analysisUploadValidator) {
        this.analysisJobService = analysisJobService;
        this.analysisJobListService = analysisJobListService;
        this.analysisUploadValidator = analysisUploadValidator;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Override
    public ResponseEntity<CreateAnalysisJobResponse> createAnalysisJob(
            @LoginUser Long userId,
            MultipartHttpServletRequest request) {
        MultipartFile file = analysisUploadValidator.validate(request);
        return ResponseEntity.accepted().body(analysisJobService.createJob(userId, file));
    }

    @GetMapping
    @Override
    public AnalysisJobListResponse getAnalysisJobs(
            @LoginUser Long userId,
            @RequestParam(defaultValue = "ALL") AnalysisJobListFilter filter,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return analysisJobListService.getJobs(userId, filter, keyword, page, size);
    }

    @GetMapping("/{jobId}")
    @Override
    public AnalysisJobResponse getAnalysisJob(@LoginUser Long userId, @PathVariable long jobId) {
        return analysisJobService.getJob(userId, jobId);
    }

    @DeleteMapping("/{jobId}")
    @Override
    public ResponseEntity<Void> deleteAnalysisJob(@LoginUser Long userId, @PathVariable long jobId) {
        analysisJobService.deleteJob(userId, jobId);
        return ResponseEntity.noContent().build();
    }
}
