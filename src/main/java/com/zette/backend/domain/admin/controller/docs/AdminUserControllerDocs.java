package com.zette.backend.domain.admin.controller.docs;

import com.zette.backend.domain.admin.dto.request.UpdateUserStatusRequest;
import com.zette.backend.domain.admin.dto.response.AdminUserListResponse;
import com.zette.backend.domain.admin.dto.response.UpdateUserStatusResponse;
import com.zette.backend.domain.member.entity.UserStatus;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;

@Tag(name = "Admin", description = "관리자 회원 관리")
public interface AdminUserControllerDocs {

    @Operation(operationId = "getAdminUsers", summary = "회원 목록 조회")
    @ApiResponse(responseCode = "200", description = "회원 목록")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    AdminUserListResponse getUsers(
            @Parameter(hidden = true) Long adminUserId, int page, int size, UserStatus status, String email);

    @Operation(operationId = "updateAdminUserStatus", summary = "회원 상태 변경")
    @ApiResponse(responseCode = "200", description = "변경된 회원 상태")
    @ApiResponse(responseCode = "400", description = "INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "LAST_ADMIN_CANNOT_BE_SUSPENDED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    UpdateUserStatusResponse updateUserStatus(
            @Parameter(hidden = true) Long adminUserId,
            Long userId,
            @Valid @RequestBody UpdateUserStatusRequest request);
}
