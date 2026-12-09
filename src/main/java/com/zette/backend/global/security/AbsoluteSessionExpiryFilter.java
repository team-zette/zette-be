package com.zette.backend.global.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class AbsoluteSessionExpiryFilter extends OncePerRequestFilter {

    private final Clock clock;

    public AbsoluteSessionExpiryFilter() {
        this(Clock.systemUTC());
    }

    AbsoluteSessionExpiryFilter(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (hasExpired(session)) {
            session.invalidate();
        }
        filterChain.doFilter(request, response);
    }

    private boolean hasExpired(HttpSession session) {
        if (session == null) {
            return false;
        }
        Object expiresAt = session.getAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE);
        return expiresAt instanceof Long expiry && Instant.now(clock).toEpochMilli() >= expiry;
    }
}
