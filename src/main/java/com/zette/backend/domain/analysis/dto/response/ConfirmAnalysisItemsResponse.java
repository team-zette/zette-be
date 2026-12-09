package com.zette.backend.domain.analysis.dto.response;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ConfirmAnalysisItemsResponse(
        @ArraySchema(
                arraySchema = @Schema(description = "확정된 항목 ID (이미 확정돼 있던 항목 포함, 요청 순서)"),
                schema = @Schema(example = "11"))
        List<Long> confirmedItemIds,
        @Schema(
                description = """
                        이 문서의 처리 전 반영 대기 변경 수 (이번 확정으로 생긴 것 포함). 0보다 크면 \
                        GET /api/analysis-jobs/{jobId}/pending-changes로 목록을 받아 반영·무시를 고르게 합니다.""",
                example = "0")
        int pendingChangeCount) {
}
