package com.zette.backend.domain.auth.controller;

import com.zette.backend.domain.auth.controller.docs.AuthControllerDocs;
import com.zette.backend.global.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController implements AuthControllerDocs {

    private final LogoutHandler logoutHandler;

    public AuthController(@Qualifier("apiLogoutHandler") LogoutHandler logoutHandler) {
        this.logoutHandler = logoutHandler;
    }

    @Override
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @LoginUser Long userId, HttpServletRequest request,
            HttpServletResponse response, Authentication authentication) {
        logoutHandler.logout(request, response, authentication);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/google")
    public ResponseEntity<Void> startGoogleLogin() {
        return ResponseEntity.status(302)
                .header(HttpHeaders.LOCATION, "/oauth2/authorization/google")
                .build();
    }
}
