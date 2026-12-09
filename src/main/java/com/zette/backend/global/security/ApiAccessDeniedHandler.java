package com.zette.backend.global.security;

import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.exception.ErrorResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class ApiAccessDeniedHandler implements AccessDeniedHandler {

    private final AuthenticationTrustResolverImpl trustResolver = new AuthenticationTrustResolverImpl();
    private final ObjectMapper objectMapper;
    private final ApiAuthenticationEntryPoint authenticationEntryPoint;

    public ApiAccessDeniedHandler(ObjectMapper objectMapper, ApiAuthenticationEntryPoint authenticationEntryPoint) {
        this.objectMapper = objectMapper;
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException, ServletException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || trustResolver.isAnonymous(authentication)) {
            authenticationEntryPoint.commence(request, response, null);
            return;
        }
        response.setStatus(CommonErrorCode.FORBIDDEN.status().value());
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(ErrorResponse.of(CommonErrorCode.FORBIDDEN)));
    }
}
