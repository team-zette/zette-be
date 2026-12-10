package com.zette.backend.domain.admin.controller.docs;

import com.zette.backend.domain.admin.dto.response.AdminStatisticsResponse;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;

@Tag(name = "Admin", description = "관리자 회원·통계 관리")
public interface AdminStatisticsControllerDocs {

    @Operation(operationId = "getAdminStatistics", summary = "이용·분석 통계 조회")
    @ApiResponse(responseCode = "200", description = "통계 조회 결과")
    @ApiResponse(responseCode = "400", description = "INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "STATISTICS_UNAVAILABLE",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    AdminStatisticsResponse getStatistics(
            @Parameter(hidden = true) Long adminUserId, LocalDate from, LocalDate to);
}
