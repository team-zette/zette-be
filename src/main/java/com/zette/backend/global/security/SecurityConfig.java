package com.zette.backend.global.security;

import com.zette.backend.domain.auth.service.OAuthLoginService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;
    private final GoogleOidcUserService googleOidcUserService;
    private final AbsoluteSessionExpiryFilter absoluteSessionExpiryFilter;
    private final OAuthLoginService oauthLoginService;
    private final ApiAccessDeniedHandler apiAccessDeniedHandler;
    private final String frontendUrl;

    public SecurityConfig(
            ApiAuthenticationEntryPoint apiAuthenticationEntryPoint,
            GoogleOidcUserService googleOidcUserService,
            AbsoluteSessionExpiryFilter absoluteSessionExpiryFilter,
            OAuthLoginService oauthLoginService,
            ApiAccessDeniedHandler apiAccessDeniedHandler,
            @Value("${zette.frontend.url:http://localhost:5173}") String frontendUrl) {
        this.apiAuthenticationEntryPoint = apiAuthenticationEntryPoint;
        this.googleOidcUserService = googleOidcUserService;
        this.absoluteSessionExpiryFilter = absoluteSessionExpiryFilter;
        this.oauthLoginService = oauthLoginService;
        this.apiAccessDeniedHandler = apiAccessDeniedHandler;
        this.frontendUrl = frontendUrl;
    }

    private static final String GOOGLE_AUTHORIZATION_PATH = "/api/auth/google";
    private static final String GOOGLE_CALLBACK_PATH = "/login/oauth2/code/google";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(Customizer.withDefaults())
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
                        .successHandler(new SessionAuthenticationSuccessHandler(
                                new SimpleUrlAuthenticationSuccessHandler(frontendUrl), oauthLoginService))
                        .failureHandler(new SimpleUrlAuthenticationFailureHandler(
                                frontendUrl + "?error=GOOGLE_AUTH_FAILED")))
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .defaultAuthenticationEntryPointFor(
                                apiAuthenticationEntryPoint,
                                request -> request.getRequestURI().startsWith("/api/"))
                        .defaultAccessDeniedHandlerFor(
                                apiAccessDeniedHandler,
                                request -> request.getRequestURI().startsWith("/api/")))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .addFilterBefore(absoluteSessionExpiryFilter, SecurityContextHolderFilter.class);

        return http.build();
    }
}
