package com.zette.backend.domain.member.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import com.zette.backend.domain.member.entity.UserRole;
import java.time.OffsetDateTime;

@Schema(description = "로그인한 사용자 정보와 현재 세션의 절대 만료 시각")
public record MeResponse(
        @Schema(description = "사용자 ID", example = "1", minimum = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        Long userId,
        @Schema(description = "이메일 (제공되지 않으면 null)", example = "user@example.com", nullable = true,
                requiredMode = Schema.RequiredMode.REQUIRED)
        String email,
        @Schema(description = "이름 (제공되지 않으면 null)", example = "홍길동", nullable = true,
                requiredMode = Schema.RequiredMode.REQUIRED)
        String name,
        @Schema(description = "사용자 권한", example = "USER", requiredMode = Schema.RequiredMode.REQUIRED)
        UserRole role,
        @Schema(description = "로그인 완료부터 8시간 후의 만료 시각. 한국 시간(+09:00), 초 단위로 반환하며 조회해도 연장되지 않습니다.",
                example = "2026-12-09T18:00:00+09:00", requiredMode = Schema.RequiredMode.REQUIRED)
        OffsetDateTime sessionExpiresAt) {
}
