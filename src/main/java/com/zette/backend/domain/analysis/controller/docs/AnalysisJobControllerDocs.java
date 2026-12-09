package com.zette.backend.domain.analysis.controller.docs;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
import com.zette.backend.domain.analysis.service.AnalysisJobListFilter;
import com.zette.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.SchemaProperty;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@Tag(name = "Analysis Jobs", description = "문서 업로드와 분석 상태")
public interface AnalysisJobControllerDocs {

    @Operation(
            operationId = "createAnalysisJob",
            summary = "문서 업로드, 분석 시작",
            description = "파일 1개(최대 25MB)를 접수합니다. 지원 형식: pdf, hwp, docx, jpg, jpeg, png",
            requestBody = @RequestBody(
                    required = true,
                    content = @Content(
                            mediaType = "multipart/form-data",
                            schemaProperties = @SchemaProperty(
                                    name = "file",
                                    schema = @Schema(type = "string", format = "binary", description = "원본 문서")))))
    @ApiResponse(
            responseCode = "202",
            description = "접수 완료",
            content = @Content(schema = @Schema(implementation = CreateAnalysisJobResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "FILE_REQUIRED, MULTIPLE_FILES_NOT_ALLOWED, FILENAME_REQUIRED, INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "413",
            description = "FILE_TOO_LARGE",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "415",
            description = "UNSUPPORTED_FILE_TYPE",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "ANALYSIS_BUSY (분석 대기 한도 초과)",
            headers = @Header(
                    name = "Retry-After",
                    description = "다시 시도하기까지 기다릴 시간(초)",
                    schema = @Schema(type = "integer", example = "30")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ResponseEntity<CreateAnalysisJobResponse> createAnalysisJob(
            @Parameter(hidden = true) Long userId,
            @Parameter(hidden = true) MultipartHttpServletRequest request);

    @Operation(
            operationId = "getAnalysisJobs",
            summary = "내 문서 목록",
            description = """
                    확정 전 문서를 마감이 가까운 순으로 먼저 보여 주고, 나머지는 최근에 접수한 순으로 보여 줍니다.
                    마감은 일정이 있으면 일정 마감(deadlineConfirmed: true), 없으면 AI가 찾은 최종 마감 항목 값\
                    (deadlineConfirmed: false)입니다. counts는 검색어에 맞는 문서의 상태별 개수이며 상태 필터와 관계없이 셉니다.""")
    @ApiResponse(
            responseCode = "200",
            description = "목록 조회 완료",
            content = @Content(schema = @Schema(implementation = AnalysisJobListResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    AnalysisJobListResponse getAnalysisJobs(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "상태 필터. ALL, PROCESSING(분석 중), FAILED(분석 실패), UNCONFIRMED(확정 전), CONFIRMED(확정됨)")
            AnalysisJobListFilter filter,
            @Parameter(description = "파일명·공고 제목 검색어 (대소문자 무시, 100자 이하)") String keyword,
            @Parameter(description = "페이지 번호 (0부터)") int page,
            @Parameter(description = "페이지 크기 (1~100)") int size);

    @Operation(
            operationId = "getAnalysisJob",
            summary = "분석 상태 조회",
            description = "본인의 작업만 조회합니다. 분석에 실패한 작업도 200으로 응답하며 failure에 원인을 담습니다.")
    @ApiResponse(
            responseCode = "200",
            description = "상태 조회 완료",
            content = @Content(schema = @Schema(implementation = AnalysisJobResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND (없거나 다른 사용자의 작업)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    AnalysisJobResponse getAnalysisJob(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 작업 ID") long jobId);

    @Operation(
            operationId = "deleteAnalysisJob",
            summary = "분석 문서 삭제",
            description = """
                    본인의 분석 문서를 영구 삭제합니다. 분석 결과·근거, 체크리스트, 일정, 반영 대기 변경도 함께 지워지며 \
                    되돌릴 수 없습니다. 분석 중(PROCESSING)인 문서는 끝난 뒤 다시 요청해야 합니다.""")
    @ApiResponse(responseCode = "204", description = "삭제 완료 (본문 없음)", content = @Content)
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_REQUEST",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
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
            description = "NOT_FOUND (없거나 다른 사용자의 작업, 이미 삭제한 작업)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "ANALYSIS_IN_PROGRESS (분석 중인 문서)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    ResponseEntity<Void> deleteAnalysisJob(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "분석 작업 ID") long jobId);
}
