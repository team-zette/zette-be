package com.zette.backend.domain.admin.dto.response;

import com.zette.backend.domain.member.entity.UserStatus;
import java.time.OffsetDateTime;

public record AdminUserResponse(Long userId, UserStatus status, OffsetDateTime createdAt) {
}
