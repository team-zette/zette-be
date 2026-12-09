package com.zette.backend.domain.analysis.controller;

import com.zette.backend.domain.analysis.controller.docs.PendingChangeControllerDocs;
import com.zette.backend.domain.analysis.dto.request.ResolvePendingChangesRequest;
import com.zette.backend.domain.analysis.dto.response.PendingChangeListResponse;
import com.zette.backend.domain.analysis.service.PendingChangeService;
import com.zette.backend.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PendingChangeController implements PendingChangeControllerDocs {

    private final PendingChangeService pendingChangeService;

    public PendingChangeController(PendingChangeService pendingChangeService) {
        this.pendingChangeService = pendingChangeService;
    }

    @GetMapping("/api/analysis-jobs/{jobId}/pending-changes")
    @Override
    public PendingChangeListResponse getPendingChanges(@LoginUser Long userId, @PathVariable long jobId) {
        return pendingChangeService.getPendingChanges(userId, jobId);
    }

    @PostMapping("/api/analysis-jobs/{jobId}/pending-changes/resolve")
    @Override
    public PendingChangeListResponse resolvePendingChanges(
            @LoginUser Long userId,
            @PathVariable long jobId,
            @Valid @RequestBody ResolvePendingChangesRequest request) {
        return pendingChangeService.resolve(userId, jobId, request);
    }
}
