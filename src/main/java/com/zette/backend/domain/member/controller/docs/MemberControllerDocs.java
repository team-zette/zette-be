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
import org.springframework.http.ResponseEntity;

@Tag(name = "Members", description = "내 정보와 계정 관리")
public interface MemberControllerDocs {

    @Operation(operationId = "getMe", summary = "내 정보 조회",
            description = "세션 쿠키로 로그인한 사용자의 정보·권한과 세션 만료 시각을 반환합니다. 조회해도 만료 시각은 연장되지 않습니다.")
    @ApiResponse(responseCode = "200", description = "내 정보와 세션 만료 시각",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = MeResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED (미로그인 또는 세션 만료)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    MeResponse getMe(@Parameter(hidden = true) Long userId, HttpServletRequest request);

    @Operation(
            operationId = "deleteMyAccount",
            summary = "회원 탈퇴",
            description = "본인 계정과 연결된 P0 데이터를 영구 삭제하고 모든 세션을 폐기합니다. 처리 중 분석도 취소되며 분석 통계는 보존됩니다.")
    @ApiResponse(responseCode = "204", description = "삭제 완료. 응답 본문 없음")
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "FORBIDDEN (CSRF 토큰 누락 또는 불일치)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND (사용자를 찾을 수 없음)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ResponseEntity<Void> deleteMyAccount(
            @Parameter(hidden = true) Long userId, @Parameter(hidden = true) HttpServletRequest request);
}
