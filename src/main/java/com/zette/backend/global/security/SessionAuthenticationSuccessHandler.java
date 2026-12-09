package com.zette.backend.global.security;

import com.zette.backend.domain.auth.service.OAuthLoginService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

public class SessionAuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final AuthenticationSuccessHandler delegate;
    private final OAuthLoginService oauthLoginService;
    private final Clock clock;

    public SessionAuthenticationSuccessHandler(
            AuthenticationSuccessHandler delegate, OAuthLoginService oauthLoginService) {
        this(delegate, oauthLoginService, Clock.systemUTC());
    }

    SessionAuthenticationSuccessHandler(
            AuthenticationSuccessHandler delegate, OAuthLoginService oauthLoginService, Clock clock) {
        this.delegate = delegate;
        this.oauthLoginService = oauthLoginService;
        this.clock = clock;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        Instant authenticatedAt = Instant.now(clock);
        HttpSession session = request.getSession(true);
        if (!(authentication.getPrincipal() instanceof OidcUser oidcUser)) {
            throw new IllegalStateException("Google OAuth 인증 주체가 아닙니다.");
        }
        session.setAttribute(
                SessionSecurityConstants.USER_ID_ATTRIBUTE,
                oauthLoginService.findGoogleUserId(oidcUser.getSubject()));
        session.setAttribute(
                SessionSecurityConstants.AUTHENTICATED_AT_ATTRIBUTE, authenticatedAt.toEpochMilli());
        session.setAttribute(
                SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE,
                authenticatedAt.plus(SessionSecurityConstants.ABSOLUTE_SESSION_TIMEOUT).toEpochMilli());
        delegate.onAuthenticationSuccess(request, response, authentication);
    }
}
