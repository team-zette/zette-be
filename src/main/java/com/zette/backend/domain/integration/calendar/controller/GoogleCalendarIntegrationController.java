package com.zette.backend.domain.integration.calendar.controller;

import com.zette.backend.domain.integration.calendar.dto.CalendarConnectionResponse;
import com.zette.backend.domain.integration.calendar.dto.CalendarExportRequest;
import com.zette.backend.domain.integration.calendar.dto.CalendarExportResponse;
import com.zette.backend.domain.integration.calendar.controller.docs.GoogleCalendarIntegrationControllerDocs;
import com.zette.backend.domain.integration.calendar.service.GoogleCalendarIntegrationService;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.security.LoginUser;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class GoogleCalendarIntegrationController implements GoogleCalendarIntegrationControllerDocs {

    private final GoogleCalendarIntegrationService service;

    public GoogleCalendarIntegrationController(GoogleCalendarIntegrationService service) {
        this.service = service;
    }

    @GetMapping("/integrations/google-calendar")
    @Override
    public CalendarConnectionResponse getConnection(@LoginUser Long userId) {
        return service.getConnection(userId);
    }

    @GetMapping("/integrations/google-calendar/authorize")
    @Override
    public ResponseEntity<Void> authorize(@LoginUser Long userId, HttpSession session) {
        return ResponseEntity.status(302)
                .header(HttpHeaders.LOCATION, service.beginAuthorization(userId, session))
                .build();
    }

    @GetMapping("/integrations/google-calendar/callback")
    @Override
    public void callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpSession session,
            HttpServletResponse response) throws IOException {
        if (error != null) {
            service.cancelAuthorization(session);
            response.sendRedirect(service.frontendIntegrationResultUrl(false));
            return;
        }
        try {
            service.completeAuthorization(session, code, state);
            response.sendRedirect(service.frontendIntegrationResultUrl(true));
        } catch (BusinessException exception) {
            response.sendRedirect(service.frontendIntegrationResultUrl(false, exception.errorCode().code()));
        }
    }

    @DeleteMapping("/integrations/google-calendar")
    @Override
    public ResponseEntity<Void> disconnect(@LoginUser Long userId) {
        service.disconnect(userId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/schedules/{scheduleId}/exports/google-calendar")
    @Override
    public ResponseEntity<CalendarExportResponse> export(
            @LoginUser Long userId,
            @PathVariable long scheduleId,
            @Valid @RequestBody CalendarExportRequest request,
            @RequestHeader(value = "X-XSRF-TOKEN", required = false) String csrfToken) {
        GoogleCalendarIntegrationService.ExportOutcome outcome = service.export(userId, scheduleId, request.action());
        return ResponseEntity.status(outcome.created() ? 201 : 200).body(outcome.response());
    }
}
