package com.zette.backend.domain.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.global.security.SessionSecurityConstants;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@SuppressWarnings({"rawtypes", "unchecked"})
class LogoutIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SessionRepository sessionRepository;

    private final List<String> sessionIds = new ArrayList<>();

    @AfterEach
    void cleanUpSessions() {
        sessionIds.forEach(sessionRepository::deleteById);
    }

    @Test
    void logoutDeletesOnlyCurrentSessionExpiresCookiesAndBlocksOldCookie() throws Exception {
        Session current = authenticatedSession(false);
        Session other = authenticatedSession(false);
        Cookie oldCookie = sessionCookie(current);
        Cookie csrfCookie = csrfCookie();

        mockMvc.perform(post("/api/auth/logout").cookie(oldCookie, csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(cookie().maxAge("SESSION", 0))
                .andExpect(cookie().path("SESSION", "/"))
                .andExpect(cookie().httpOnly("SESSION", true))
                .andExpect(cookie().maxAge("XSRF-TOKEN", 0));

        assertThat(sessionRepository.findById(current.getId())).isNull();
        Session remaining = sessionRepository.findById(other.getId());
        assertThat(remaining).isNotNull();
        assertThat((Object) remaining.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY))
                .isNotNull();

        for (String path : List.of("/api/me", "/api/analysis-jobs")) {
            mockMvc.perform(get(path).cookie(oldCookie))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        mockMvc.perform(post("/api/auth/logout").cookie(oldCookie, csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anonymousLogoutReturns401WithOrWithoutCsrf(boolean withCsrf) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/auth/logout");
        if (withCsrf) {
            Cookie csrf = csrfCookie();
            request.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void expiredSessionReturns401WithOrWithoutCsrf(boolean withCsrf) throws Exception {
        Session session = authenticatedSession(true);
        MockHttpServletRequestBuilder request = post("/api/auth/logout").cookie(sessionCookie(session));
        if (withCsrf) {
            Cookie csrf = csrfCookie();
            request.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(sessionRepository.findById(session.getId())).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void missingOrInvalidCsrfReturns403AndPreservesSession(boolean invalidToken) throws Exception {
        Session session = authenticatedSession(false);
        MockHttpServletRequestBuilder request = post("/api/auth/logout").cookie(sessionCookie(session));
        if (invalidToken) {
            request.cookie(csrfCookie()).header("X-XSRF-TOKEN", "invalid-token");
        }
        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(sessionRepository.findById(session.getId())).isNotNull();
    }

    @Test
    void getRequestDoesNotLogOut() throws Exception {
        Session session = authenticatedSession(false);
        mockMvc.perform(get("/api/auth/logout").cookie(sessionCookie(session)))
                .andExpect(status().isMethodNotAllowed());
        assertThat(sessionRepository.findById(session.getId())).isNotNull();
    }

    @Test
    void oauthSessionWithoutInternalUserIdCannotLogOutAsAuthenticatedUser() throws Exception {
        Session session = authenticatedSession(false);
        session.removeAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE);
        sessionRepository.save(session);
        Cookie csrf = csrfCookie();
        mockMvc.perform(post("/api/auth/logout").cookie(sessionCookie(session), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void openApiDocumentsLogoutWithEmpty204AndAuthenticationErrors() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.operationId").value("logout"))
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['204'].content").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.parameters").doesNotExist());
    }

    private Cookie csrfCookie() throws Exception {
        Cookie cookie = mockMvc.perform(get("/api/auth/google"))
                .andExpect(status().isFound())
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        return cookie;
    }

    private Session authenticatedSession(boolean expired) {
        Session session = sessionRepository.createSession();
        session.setAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE, 1L);
        session.setAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE,
                Instant.now().plusSeconds(expired ? -1 : 3600).toEpochMilli());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "test-user", null, AuthorityUtils.createAuthorityList("ROLE_USER"));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(authentication));
        sessionRepository.save(session);
        sessionIds.add(session.getId());
        return session;
    }

    private Cookie sessionCookie(Session session) {
        return new Cookie("SESSION", Base64.getEncoder()
                .encodeToString(session.getId().getBytes(StandardCharsets.UTF_8)));
    }
}
