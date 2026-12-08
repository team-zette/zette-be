package com.zette.backend.global.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;
    private final GoogleOidcUserService googleOidcUserService;

    public SecurityConfig(
            ApiAuthenticationEntryPoint apiAuthenticationEntryPoint,
            GoogleOidcUserService googleOidcUserService) {
        this.apiAuthenticationEntryPoint = apiAuthenticationEntryPoint;
        this.googleOidcUserService = googleOidcUserService;
    }

    private static final String GOOGLE_AUTHORIZATION_PATH = "/api/auth/google";
    private static final String GOOGLE_CALLBACK_PATH = "/login/oauth2/code/google";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                GOOGLE_AUTHORIZATION_PATH,
                                GOOGLE_CALLBACK_PATH,
                                "/oauth2/**",
                                "/login/**",
                                "/actuator/health",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .oauth2Login(oauth2 -> oauth2
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(googleOidcUserService))
                        .failureHandler(new SimpleUrlAuthenticationFailureHandler(
                                "/login?error=GOOGLE_AUTH_FAILED")))
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .defaultAuthenticationEntryPointFor(
                                apiAuthenticationEntryPoint,
                                request -> request.getRequestURI().startsWith("/api/")));

        return http.build();
    }
}
