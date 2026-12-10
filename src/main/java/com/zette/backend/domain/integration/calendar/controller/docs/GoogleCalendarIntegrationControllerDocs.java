package com.zette.backend.domain.integration.calendar.controller.docs;

import com.zette.backend.domain.integration.calendar.dto.CalendarConnectionResponse;
import com.zette.backend.domain.integration.calendar.dto.CalendarExportRequest;
import com.zette.backend.domain.integration.calendar.dto.CalendarExportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.http.ResponseEntity;

@Tag(name = "Google Calendar", description = "사용자 요청 기반 Google Calendar 연동")
public interface GoogleCalendarIntegrationControllerDocs {

    @Operation(summary = "Google Calendar 연결 상태 조회")
    @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = CalendarConnectionResponse.class)))
    CalendarConnectionResponse getConnection(@Parameter(hidden = true) Long userId);

    @Operation(summary = "Google Calendar 연결 시작", description = "Google 권한 동의 화면으로 이동합니다.")
    @ApiResponse(responseCode = "302", description = "Google 권한 동의 화면으로 이동")
    ResponseEntity<Void> authorize(@Parameter(hidden = true) Long userId, HttpSession session);

    @Operation(summary = "Google Calendar 연결 callback")
    void callback(String code, String state, String error, HttpSession session, jakarta.servlet.http.HttpServletResponse response) throws IOException;

    @Operation(summary = "Google Calendar 연결 해제", description = "내부 일정과 이미 등록된 외부 이벤트는 유지합니다.")
    @ApiResponse(responseCode = "204", description = "연결 해제 완료")
    ResponseEntity<Void> disconnect(@Parameter(hidden = true) Long userId);

    @Operation(summary = "일정을 Google Calendar에 등록·수정")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "외부 이벤트 등록 완료", content = @Content(schema = @Schema(implementation = CalendarExportResponse.class))),
            @ApiResponse(responseCode = "200", description = "기존 외부 이벤트 반환 또는 수정 완료", content = @Content(schema = @Schema(implementation = CalendarExportResponse.class))),
            @ApiResponse(responseCode = "404", description = "일정 또는 기존 외부 이벤트를 찾을 수 없음"),
            @ApiResponse(responseCode = "409", description = "날짜 없음 또는 재인증 필요"),
            @ApiResponse(responseCode = "502", description = "Google Calendar 처리 실패")
    })
    ResponseEntity<CalendarExportResponse> export(
            @Parameter(hidden = true) Long userId,
            long scheduleId,
            CalendarExportRequest request,
            @Parameter(
                    name = "X-XSRF-TOKEN",
                    in = ParameterIn.HEADER,
                    required = true,
                    description = "브라우저의 XSRF-TOKEN 쿠키 값") String csrfToken);
}
