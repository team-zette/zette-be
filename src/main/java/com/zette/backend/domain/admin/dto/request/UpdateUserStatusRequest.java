package com.zette.backend.domain.admin.dto.request;

import com.zette.backend.domain.member.entity.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserStatusRequest(
        @NotNull UserStatus status,
        @NotBlank @Size(max = 500) String reason) {
}
