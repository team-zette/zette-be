package com.zette.backend.domain.checklist.controller.docs;

import com.zette.backend.domain.checklist.dto.request.CreateChecklistRequest;
import com.zette.backend.domain.checklist.dto.response.ChecklistListResponse;
import com.zette.backend.domain.checklist.dto.response.ChecklistResponse;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

@Tag(name = "Checklists", description = "확정한 서류·할 일로 만드는 체크리스트")
public interface ChecklistControllerDocs {

    @Operation(
            operationId = "createChecklist",
            summary = "체크리스트 생성",
            description = """
                    확정했고 제외하지 않은 "제출 서류"·"해야 할 일" 항목으로 체크리스트를 만듭니다. 분석 작업 1개당 1개이며, \
                    이미 있으면 새로 만들지 않고 기존 체크리스트를 200으로 돌려줍니다. 항목 이름은 확정값의 text입니다.""")
    @ApiResponse(
            responseCode = "201",
            description = "새로 만듦",
            content = @Content(schema = @Schema(implementation = ChecklistResponse.class)))
    @ApiResponse(
            responseCode = "200",
            description = "이미 있는 체크리스트",
            content = @Content(schema = @Schema(implementation = ChecklistResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST (jobId가 없거나 1 미만)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND (없거나 다른 사용자의 작업)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "NO_CONFIRMED_ITEMS (체크리스트로 만들 확정 항목 없음)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ResponseEntity<ChecklistResponse> createChecklist(
            @Parameter(hidden = true) Long userId, CreateChecklistRequest request);

    @Operation(operationId = "getChecklists", summary = "체크리스트 목록", description = "최근에 만든 체크리스트부터 조회합니다.")
    @ApiResponse(
            responseCode = "200",
            description = "목록",
            content = @Content(schema = @Schema(implementation = ChecklistListResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST (page는 0 이상, size는 1~100)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ChecklistListResponse getChecklists(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "페이지 번호 (0부터)") int page,
            @Parameter(description = "페이지 크기 (1~100)") int size);

    @Operation(operationId = "getChecklist", summary = "체크리스트 상세", description = "삭제한 항목은 빼고 보여 줍니다.")
    @ApiResponse(
            responseCode = "200",
            description = "체크리스트",
            content = @Content(schema = @Schema(implementation = ChecklistResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND (없거나 다른 사용자의 체크리스트)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ChecklistResponse getChecklist(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "체크리스트 ID") long checklistId);
}
