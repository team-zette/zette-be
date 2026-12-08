package com.zette.backend.domain.checklist.controller;

import com.zette.backend.domain.checklist.controller.docs.ChecklistControllerDocs;
import com.zette.backend.domain.checklist.dto.request.CreateChecklistRequest;
import com.zette.backend.domain.checklist.dto.request.UpdateChecklistItemRequest;
import com.zette.backend.domain.checklist.dto.response.ChecklistItemResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistListResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistResponse;
import com.zette.backend.domain.checklist.service.ChecklistService;
import com.zette.backend.domain.checklist.service.ChecklistService.ChecklistCreation;
import com.zette.backend.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChecklistController implements ChecklistControllerDocs {

    private final ChecklistService checklistService;

    public ChecklistController(ChecklistService checklistService) {
        this.checklistService = checklistService;
    }

    @PostMapping("/api/checklists")
    @Override
    public ResponseEntity<ChecklistResponse> createChecklist(
            @LoginUser Long userId, @Valid @RequestBody CreateChecklistRequest request) {
        ChecklistCreation creation = checklistService.create(userId, request.jobId());
        return ResponseEntity.status(creation.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(creation.checklist());
    }

    @GetMapping("/api/checklists")
    @Override
    public ChecklistListResponse getChecklists(
            @LoginUser Long userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return checklistService.getChecklists(userId, page, size);
    }

    @GetMapping("/api/checklists/{checklistId}")
    @Override
    public ChecklistResponse getChecklist(@LoginUser Long userId, @PathVariable long checklistId) {
        return checklistService.getChecklist(userId, checklistId);
    }

    @PatchMapping("/api/checklist-items/{itemId}")
    @Override
    public ChecklistItemResponse updateChecklistItem(
            @LoginUser Long userId, @PathVariable long itemId, @RequestBody UpdateChecklistItemRequest request) {
        return checklistService.updateItem(userId, itemId, request);
    }

    @DeleteMapping("/api/checklist-items/{itemId}")
    @Override
    public ResponseEntity<Void> deleteChecklistItem(@LoginUser Long userId, @PathVariable long itemId) {
        checklistService.deleteItem(userId, itemId);
        return ResponseEntity.noContent().build();
    }
}
