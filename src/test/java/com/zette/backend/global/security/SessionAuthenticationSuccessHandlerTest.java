package com.zette.backend.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.auth.service.OAuthLoginService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;

class SessionAuthenticationSuccessHandlerTest {

    @Test
    void storesAuthenticatedAtAndAbsoluteExpiryAtLogin() throws Exception {
        OAuthLoginService oauthLoginService = mock(OAuthLoginService.class);
        Instant authenticatedAt = Instant.parse("2026-12-09T01:00:00Z");
        SessionAuthenticationSuccessHandler handler = new SessionAuthenticationSuccessHandler(
                new SimpleUrlAuthenticationSuccessHandler("http://localhost:5173"),
                oauthLoginService,
                Clock.fixed(authenticatedAt, ZoneOffset.UTC));
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Authentication authentication = mock(Authentication.class);
        OidcUser oidcUser = mock(OidcUser.class);
        when(authentication.getPrincipal()).thenReturn(oidcUser);
        when(oidcUser.getSubject()).thenReturn("google-sub-123");
        when(oauthLoginService.findGoogleUserId("google-sub-123")).thenReturn(1L);

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(request.getSession().getAttribute(SessionSecurityConstants.AUTHENTICATED_AT_ATTRIBUTE))
                .isEqualTo(authenticatedAt.toEpochMilli());
        assertThat(request.getSession().getAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE))
                .isEqualTo(1L);
        assertThat(request.getSession().getAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE))
                .isEqualTo(authenticatedAt.plus(Duration.ofHours(8)).toEpochMilli());
        assertThat(response.getRedirectedUrl()).isEqualTo("http://localhost:5173");
    }
}
