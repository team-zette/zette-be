package com.zette.backend.domain.analysis.controller.docs;

import com.zette.backend.domain.analysis.dto.request.ConfirmAnalysisItemsRequest;
import com.zette.backend.domain.analysis.dto.request.UpdateAnalysisItemRequest;
import com.zette.backend.domain.analysis.dto.response.AnalysisItemResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisResultResponse;
import com.zette.backend.domain.analysis.dto.response.ConfirmAnalysisItemsResponse;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Analysis Results", description = "분석 결과 검토와 항목 수정·확정")
public interface AnalysisResultControllerDocs {

    @Operation(
            operationId = "getAnalysisResult",
            summary = "분석 결과와 근거 조회",
            description = "분석이 완료된 본인의 작업만 조회합니다. 6개 필드를 항상 포함하며, 각 필드는 정렬 순서대로 항목을 담습니다.")
    @ApiResponse(
            responseCode = "200",
            description = "결과 조회 완료",
            content = @Content(schema = @Schema(implementation = AnalysisResultResponse.class)))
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
            description = "NOT_FOUND (없거나 다른 사용자의 작업)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "RESULT_NOT_READY (분석 중이거나 실패한 작업)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    AnalysisResultResponse getAnalysisResult(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 작업 ID") long jobId);

    @Operation(
            operationId = "updateAnalysisItem",
            summary = "항목 수정·제외",
            description = """
                    보낸 값만 변경합니다. editedValue를 null로 보내면 수정값을 취소합니다.
                    확정된 항목을 변경하면 confirmationStatus가 NEEDS_RECONFIRM이 되며, 다시 확정하기 전까지 \
                    체크리스트·일정에는 반영되지 않습니다.""")
    @ApiResponse(
            responseCode = "200",
            description = "변경된 항목",
            content = @Content(schema = @Schema(implementation = AnalysisItemResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST (보낸 값이 없거나 형식이 다름)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND (없거나 다른 사용자의 항목)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    AnalysisItemResponse updateAnalysisItem(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 항목 ID") long itemId,
            UpdateAnalysisItemRequest request);

    @Operation(
            operationId = "confirmAnalysisItems",
            summary = "항목 확정",
            description = """
                    선택한 항목만 확정합니다. 현재 값(수정값이 있으면 수정값, 없으면 AI 값)을 확정값으로 저장하며, \
                    체크리스트·일정은 이 값으로 만듭니다. 제외한 항목은 "제외로 확정"되며 확정값이 비고 체크리스트·일정에서 \
                    빠집니다. 이미 확정한 항목은 그대로 두고 결과에 포함합니다.
                    다시 확정한 항목으로 이미 만든 체크리스트 항목·일정이 있으면 바로 바꾸지 않고 반영 대기 변경을 만들며, \
                    pendingChangeCount가 0보다 크면 반영 대기 변경 조회 API로 확인합니다.
                    하나라도 확정할 수 없으면 아무것도 확정하지 않습니다.""")
    @ApiResponse(
            responseCode = "200",
            description = "확정 완료",
            content = @Content(schema = @Schema(implementation = ConfirmAnalysisItemsResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST (빈 목록, 이 문서의 항목이 아닌 ID)",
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
            description = """
                    RESULT_NOT_READY (분석 중이거나 실패한 작업), \
                    ITEM_HAS_NO_VALUE (문서에서 찾지 못한 항목을 값 입력 없이 확정)""",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ConfirmAnalysisItemsResponse confirmAnalysisItems(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 작업 ID") long jobId,
            ConfirmAnalysisItemsRequest request);
}
