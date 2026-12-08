package com.zette.backend.global.security;

import com.zette.backend.domain.auth.service.OAuthLoginService;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.stereotype.Component;

@Component
public class GoogleOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService delegate = new OidcUserService();
    private final OAuthLoginService oauthLoginService;

    public GoogleOidcUserService(OAuthLoginService oauthLoginService) {
        this.oauthLoginService = oauthLoginService;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws AuthenticationException {
        OidcUser oidcUser = delegate.loadUser(userRequest);
        oauthLoginService.loginWithGoogle(oidcUser);
        return oidcUser;
    }
}
