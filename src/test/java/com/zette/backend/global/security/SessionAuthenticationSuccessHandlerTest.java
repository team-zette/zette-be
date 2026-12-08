package com.zette.backend.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

class SessionAuthenticationSuccessHandlerTest {

    @Test
    void storesAuthenticatedAtAndAbsoluteExpiryAtLogin() throws Exception {
        AuthenticationSuccessHandler delegate = mock(AuthenticationSuccessHandler.class);
        Instant authenticatedAt = Instant.parse("2026-12-09T01:00:00Z");
        SessionAuthenticationSuccessHandler handler = new SessionAuthenticationSuccessHandler(
                delegate, Clock.fixed(authenticatedAt, ZoneOffset.UTC));
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Authentication authentication = mock(Authentication.class);

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(request.getSession().getAttribute(SessionSecurityConstants.AUTHENTICATED_AT_ATTRIBUTE))
                .isEqualTo(authenticatedAt.toEpochMilli());
        assertThat(request.getSession().getAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE))
                .isEqualTo(authenticatedAt.plus(Duration.ofHours(8)).toEpochMilli());
        verify(delegate).onAuthenticationSuccess(request, response, authentication);
    }
}
