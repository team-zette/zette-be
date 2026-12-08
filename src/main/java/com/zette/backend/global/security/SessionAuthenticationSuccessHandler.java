package com.zette.backend.global.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

public class SessionAuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final AuthenticationSuccessHandler delegate;
    private final Clock clock;

    public SessionAuthenticationSuccessHandler(AuthenticationSuccessHandler delegate) {
        this(delegate, Clock.systemUTC());
    }

    SessionAuthenticationSuccessHandler(AuthenticationSuccessHandler delegate, Clock clock) {
        this.delegate = delegate;
        this.clock = clock;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        Instant authenticatedAt = Instant.now(clock);
        HttpSession session = request.getSession(true);
        session.setAttribute(
                SessionSecurityConstants.AUTHENTICATED_AT_ATTRIBUTE, authenticatedAt.toEpochMilli());
        session.setAttribute(
                SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE,
                authenticatedAt.plus(SessionSecurityConstants.ABSOLUTE_SESSION_TIMEOUT).toEpochMilli());
        delegate.onAuthenticationSuccess(request, response, authentication);
    }
}
