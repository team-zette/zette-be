package com.zette.backend.domain.analysis.controller.docs;

import com.zette.backend.domain.analysis.dto.request.ResolvePendingChangesRequest;
import com.zette.backend.domain.analysis.dto.response.PendingChangeListResponse;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Pending Changes", description = "재확정 후 체크리스트·일정에 반영할 변경 확인과 반영·무시")
public interface PendingChangeControllerDocs {

    @Operation(
            operationId = "getPendingChanges",
            summary = "반영 대기 변경 조회",
            description = """
                    체크리스트·일정을 만든 뒤 항목을 고쳐 다시 확정하면 생기는, 아직 처리하지 않은 변경입니다. \
                    대상마다 최신 1개만 있으며, 사용자가 대상을 직접 삭제한 변경은 빠집니다. \
                    이름·날짜 중 이전 확정값에서 실제로 바뀐 부분만 after에 반영되어 있습니다.""")
    @ApiResponse(
            responseCode = "200",
            description = "조회 완료 (없으면 빈 배열)",
            content = @Content(schema = @Schema(implementation = PendingChangeListResponse.class)))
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
    PendingChangeListResponse getPendingChanges(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 작업 ID") long jobId);

    @Operation(
            operationId = "resolvePendingChanges",
            summary = "반영 대기 변경 반영·무시",
            description = """
                    반영할 변경은 체크리스트 항목·일정에 새 값을 덮어쓰고(체크리스트 완료 체크는 유지), 무시할 변경은 \
                    대상을 그대로 둡니다. 한 번에 처리하며 하나라도 실패하면 모두 취소됩니다. \
                    이미 처리한 변경 ID는 건너뛰고, 대상이 그사이 삭제된 변경은 무시로 처리합니다. \
                    응답은 처리 후 남은 변경 목록입니다.""")
    @ApiResponse(
            responseCode = "200",
            description = "처리 완료, 남은 변경 목록",
            content = @Content(schema = @Schema(implementation = PendingChangeListResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = """
                    INVALID_REQUEST (배열 누락, 두 배열 모두 비어 있음, 두 배열에 같은 ID, \
                    이 문서의 변경이 아닌 ID)""",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND (없거나 다른 사용자의 작업)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    PendingChangeListResponse resolvePendingChanges(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 작업 ID") long jobId,
            ResolvePendingChangesRequest request);
}
