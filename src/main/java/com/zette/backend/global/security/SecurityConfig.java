package com.zette.backend.global.security;

import com.zette.backend.domain.auth.service.OAuthLoginService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;
    private final GoogleOidcUserService googleOidcUserService;
    private final AbsoluteSessionExpiryFilter absoluteSessionExpiryFilter;
    private final OAuthLoginService oauthLoginService;

    public SecurityConfig(
            ApiAuthenticationEntryPoint apiAuthenticationEntryPoint,
            GoogleOidcUserService googleOidcUserService,
            AbsoluteSessionExpiryFilter absoluteSessionExpiryFilter,
            OAuthLoginService oauthLoginService) {
        this.apiAuthenticationEntryPoint = apiAuthenticationEntryPoint;
        this.googleOidcUserService = googleOidcUserService;
        this.absoluteSessionExpiryFilter = absoluteSessionExpiryFilter;
        this.oauthLoginService = oauthLoginService;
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
                                new SavedRequestAwareAuthenticationSuccessHandler(), oauthLoginService))
                        .failureHandler(new SimpleUrlAuthenticationFailureHandler(
                                "/login?error=GOOGLE_AUTH_FAILED")))
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .defaultAuthenticationEntryPointFor(
                                apiAuthenticationEntryPoint,
                                request -> request.getRequestURI().startsWith("/api/")))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterBefore(absoluteSessionExpiryFilter, SecurityContextHolderFilter.class);

        return http.build();
    }
}
