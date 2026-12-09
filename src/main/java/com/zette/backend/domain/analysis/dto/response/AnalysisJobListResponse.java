package com.zette.backend.domain.analysis.dto.response;

import com.zette.backend.domain.analysis.entity.AnalysisFailureCode;
import com.zette.backend.domain.analysis.entity.AnalysisJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public record AnalysisJobListResponse(
        List<Item> items,
        @Schema(description = "페이지 번호 (0부터)", example = "0") int page,
        @Schema(description = "페이지 크기", example = "20") int size,
        @Schema(description = "필터·검색에 맞는 문서 수", example = "1") long totalElements,
        @Schema(description = "검색어에 맞는 문서의 상태별 개수. 상태 필터와 관계없이 센다.") Counts counts) {

    @Schema(name = "AnalysisJobListItem")
    public record Item(
            @Schema(description = "분석 작업 ID", example = "123") Long jobId,
            @Schema(description = "원본 파일명", example = "sample-notice.pdf") String fileName,
            @Schema(
                    description = "공고 제목. AI가 찾지 못했거나 분석 전이면 null (화면에서는 파일명으로 대신 표시)",
                    nullable = true,
                    example = "2026년 청년 월세 지원사업 참여자 모집 공고")
            String title,
            @Schema(description = "작업 상태", example = "SUCCEEDED") AnalysisJobStatus status,
            @Schema(
                    description = "분석 중(PROCESSING)일 때의 단계. QUEUED: 순서 기다리는 중, ANALYZING: 분석 중. "
                            + "분석 중이 아니면 null",
                    nullable = true,
                    example = "ANALYZING")
            AnalysisProcessingStage processingStage,
            @Schema(description = "접수 시각", example = "2026-11-02T10:00:00+09:00") OffsetDateTime createdAt,
            @Schema(description = "종료 시각. 처리 중이면 null", nullable = true, example = "2026-11-02T10:01:12+09:00")
            OffsetDateTime completedAt,
            @Schema(description = "실패 코드. 실패·시간초과가 아니면 null", nullable = true, example = "OCR_FAILED")
            AnalysisFailureCode failureCode,
            @Schema(description = "제외하지 않은 항목 수 (confirmedCount + unconfirmedCount)", example = "12") long itemCount,
            @Schema(description = "확정한 항목 수", example = "9") long confirmedCount,
            @Schema(description = "확정 전 항목 수 (재확정 필요 포함)", example = "3") long unconfirmedCount,
            @Schema(description = "제외한 항목 수", example = "1") long excludedCount,
            @Schema(
                    description = "체크리스트 전체 항목 수 (완료 포함, 삭제한 항목 제외). 체크리스트가 없으면 0",
                    example = "6")
            long todoCount,
            @Schema(description = "체크리스트에서 완료한 항목 수. 체크리스트가 없으면 0", example = "4") long todoDoneCount,
            @Schema(description = "이 문서로 만든 일정 수", example = "2") long scheduleCount,
            @Schema(
                    description = "마감. 날짜만 있으면 2026-10-20, 시각까지 있으면 2026-10-09T18:00:00+09:00. 없으면 null",
                    nullable = true,
                    example = "2026-10-09T18:00:00+09:00")
            String deadline,
            @Schema(description = "마감에 시각이 있는지. 마감이 없으면 null", nullable = true, example = "true")
            Boolean deadlineHasTime,
            @Schema(
                    description = "일정으로 만든 마감이면 true, AI가 찾은 최종 마감 항목 값이면 false. 마감이 없으면 null",
                    nullable = true,
                    example = "false")
            Boolean deadlineConfirmed) {

        /** 마감이 없으면 {@code deadline} 관련 값은 모두 null이다. */
        public static Item of(
                Long jobId, String fileName, String title, AnalysisJobStatus status,
                AnalysisProcessingStage processingStage, Instant createdAt, Instant completedAt,
                AnalysisFailureCode failureCode, long itemCount, long confirmedCount, long unconfirmedCount,
                long excludedCount, long todoCount, long todoDoneCount, long scheduleCount,
                String deadline, Boolean deadlineHasTime, Boolean deadlineConfirmed) {
            return new Item(
                    jobId, fileName, title, status, processingStage, ApiDateTime.from(createdAt),
                    ApiDateTime.from(completedAt), failureCode,
                    itemCount, confirmedCount, unconfirmedCount, excludedCount, todoCount, todoDoneCount, scheduleCount,
                    deadline, deadlineHasTime, deadlineConfirmed);
        }
    }

    @Schema(name = "AnalysisJobListCounts")
    public record Counts(
            @Schema(description = "전체", example = "8") long all,
            @Schema(description = "분석 중", example = "1") long processing,
            @Schema(description = "분석 실패 (실패·시간초과)", example = "1") long failed,
            @Schema(description = "확정 전 항목이 있는 문서", example = "3") long unconfirmed,
            @Schema(description = "모두 확정한 문서", example = "3") long confirmed) {
    }
}
