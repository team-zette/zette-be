package com.zette.backend.domain.auth.controller.docs;

import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

@Tag(name = "Auth", description = "로그인과 현재 세션 로그아웃")
public interface AuthControllerDocs {

    @Operation(operationId = "logout", summary = "로그아웃",
            description = "현재 세션과 인증 정보를 폐기하고 세션·CSRF 쿠키를 만료합니다. 다른 세션은 유지합니다. "
                    + "XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더에 보내야 합니다.")
    @ApiResponse(responseCode = "204", description = "로그아웃 완료 (빈 본문)", content = @Content)
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED (미로그인 또는 세션 만료)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN (인증된 요청의 CSRF 토큰 누락 또는 불일치)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    ResponseEntity<Void> logout(
            @Parameter(hidden = true) Long userId, HttpServletRequest request,
            HttpServletResponse response, @Parameter(hidden = true) Authentication authentication);
}
