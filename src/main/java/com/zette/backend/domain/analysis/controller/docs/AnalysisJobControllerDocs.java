package com.zette.backend.domain.analysis.controller.docs;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobResponse;
import com.zette.backend.domain.analysis.dto.response.CreateAnalysisJobResponse;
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

    @Operation(operationId = "getAnalysisJobs", summary = "내 분석 목록", description = "최근에 접수한 작업부터 조회합니다.")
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
}
