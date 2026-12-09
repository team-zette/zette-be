package com.zette.backend.domain.member.controller.docs;

import com.zette.backend.domain.member.dto.response.MeResponse;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

@Tag(name = "Members", description = "내 정보와 세션 확인")
public interface MemberControllerDocs {

    @Operation(operationId = "getMe", summary = "내 정보 조회",
            description = "세션 쿠키로 로그인한 사용자의 정보와 세션 만료 시각을 반환합니다. 조회해도 만료 시각은 연장되지 않습니다.")
    @ApiResponse(responseCode = "200", description = "내 정보와 세션 만료 시각",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = MeResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED (미로그인 또는 세션 만료)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    MeResponse getMe(@Parameter(hidden = true) Long userId, HttpServletRequest request);
}
