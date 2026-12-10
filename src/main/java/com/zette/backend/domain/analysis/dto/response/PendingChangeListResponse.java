package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.PendingChangeTargetType;
import com.zette.backend.domain.analysis.entity.PendingChangeType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record PendingChangeListResponse(
        @Schema(description = "처리 전 변경. 변경 ID 오름차순") List<Item> items) {

    public record Item(
            @Schema(description = "변경 ID", example = "41") Long changeId,
            @Schema(description = "변경을 일으킨 분석 항목 ID", example = "12") Long sourceItemId,
            @Schema(description = "대상 종류", example = "SCHEDULE") PendingChangeTargetType targetType,
            @Schema(description = "대상 체크리스트 항목 ID 또는 일정 ID", example = "31") Long targetId,
            @Schema(description = "변경 종류", example = "UPDATE") PendingChangeType changeType,
            @Schema(
                    description = """
                            변경 전 값 (변경을 만든 시점의 대상 값). 체크리스트 항목은 { name }, \
                            일정은 { type, name, startDate, endDate, deadline } (날짜는 일정 조회 응답과 같은 모양)""",
                    example = """
                            {"type": "DEADLINE", "name": "서류 제출 마감", "startDate": null, "endDate": null, \
                            "deadline": "2026-11-10"}""")
            JsonNode before,
            @Schema(
                    description = "변경 후 값. 모양은 before와 같고, 삭제(DELETE)면 null",
                    nullable = true,
                    example = """
                            {"type": "DEADLINE", "name": "서류 제출 마감", "startDate": null, "endDate": null, \
                            "deadline": "2026-11-12T18:00+09:00"}""")
            JsonNode after) {
    }
}
