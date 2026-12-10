package com.zette.backend.domain.schedule.controller.docs;

import com.zette.backend.domain.schedule.dto.request.CreateSchedulesRequest;
import com.zette.backend.domain.schedule.dto.response.CreateSchedulesResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleListResponse;
import com.zette.backend.domain.schedule.dto.response.ScheduleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

@Tag(name = "Schedules", description = "서비스 내부 일정")
public interface ScheduleControllerDocs {

    @Operation(
            summary = "일정 생성",
            description = "확정된 분석 항목으로 일정을 생성합니다. 이미 생성된 작업이면 기존 일정을 반환합니다.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "일정 생성 완료",
                    content = @Content(schema = @Schema(implementation = CreateSchedulesResponse.class))),
            @ApiResponse(
                    responseCode = "200",
                    description = "기존 일정 반환",
                    content = @Content(schema = @Schema(implementation = CreateSchedulesResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "잘못된 요청",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"INVALID_REQUEST\",\"message\":\"요청 값을 확인해 주세요.\"}"))),
            @ApiResponse(
                    responseCode = "404",
                    description = "분석 작업을 찾을 수 없음",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"NOT_FOUND\",\"message\":\"분석 작업을 찾을 수 없습니다.\"}"))),
            @ApiResponse(
                    responseCode = "409",
                    description = "확정된 일정 생성 대상 항목이 없음",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"NO_CONFIRMED_ITEMS\",\"message\":\"일정으로 만들 확정 항목이 없습니다.\"}")))
    })
    ResponseEntity<CreateSchedulesResponse> createSchedules(
            @Parameter(hidden = true) Long userId,
            CreateSchedulesRequest request,
            @Parameter(
                    name = "X-XSRF-TOKEN",
                    in = ParameterIn.HEADER,
                    required = true,
                    description = "브라우저의 XSRF-TOKEN 쿠키 값") String csrfToken);

    @Operation(summary = "일정 목록 조회", description = "기간 조건에 맞는 삭제되지 않은 내부 일정을 조회합니다.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "일정 목록 조회 완료",
                    content = @Content(schema = @Schema(implementation = ScheduleListResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "잘못된 조회 기간",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"INVALID_REQUEST\",\"message\":\"요청 값을 확인해 주세요.\"}")))
    })
    ScheduleListResponse getSchedules(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "조회 시작일 (YYYY-MM-DD)") String from,
            @Parameter(description = "조회 종료일 (YYYY-MM-DD)") String to);

    @Operation(summary = "일정 수정", description = "일정 이름 또는 마감일을 수정합니다.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "일정 수정 완료",
                    content = @Content(schema = @Schema(implementation = ScheduleResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "잘못된 요청",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"INVALID_REQUEST\",\"message\":\"요청 값을 확인해 주세요.\"}"))),
            @ApiResponse(
                    responseCode = "404",
                    description = "일정을 찾을 수 없음",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"NOT_FOUND\",\"message\":\"일정을 찾을 수 없습니다.\"}")))
    })
    ScheduleResponse updateSchedule(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "일정 ID") long scheduleId,
            JsonNode requestBody,
            @Parameter(
                    name = "X-XSRF-TOKEN",
                    in = ParameterIn.HEADER,
                    required = true,
                    description = "브라우저의 XSRF-TOKEN 쿠키 값") String csrfToken);

    @Operation(summary = "일정 삭제", description = "내부 일정을 삭제 표시합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "일정 삭제 완료"),
            @ApiResponse(
                    responseCode = "404",
                    description = "일정을 찾을 수 없음",
                    content = @Content(schema = @Schema(type = "object", example = "{\"code\":\"NOT_FOUND\",\"message\":\"일정을 찾을 수 없습니다.\"}")))
    })
    ResponseEntity<Void> deleteSchedule(
            @Parameter(hidden = true) Long userId,
            @Parameter(description = "일정 ID") long scheduleId,
            @Parameter(
                    name = "X-XSRF-TOKEN",
                    in = ParameterIn.HEADER,
                    required = true,
                    description = "브라우저의 XSRF-TOKEN 쿠키 값") String csrfToken);
}
