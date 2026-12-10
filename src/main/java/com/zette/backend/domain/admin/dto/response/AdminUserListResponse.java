package com.zette.backend.domain.admin.dto.response;

import java.util.List;

public record AdminUserListResponse(
        List<AdminUserResponse> items,
        int page,
        int size,
        long totalElements,
        StatusCounts statusCounts) {

    public record StatusCounts(long active, long suspended) {
    }
}
