package com.zette.backend.domain.member.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.global.security.SessionSecurityConstants;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@ActiveProfiles("local")
@SpringBootTest
@AutoConfigureMockMvc
@SuppressWarnings({"rawtypes", "unchecked"})
class MemberControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SessionRepository sessionRepository;

    @MockitoBean
    private UserRepository userRepository;

    private final List<String> sessionIds = new ArrayList<>();

    @AfterEach
    void cleanUpSessions() {
        sessionIds.forEach(sessionRepository::deleteById);
    }

    @Test
    void returnsCurrentUserAndDoesNotExtendExpiryOnRepeatedRequests() throws Exception {
        stubUser("user@example.com", "홍길동");
        long expiry = Instant.now().plusSeconds(3600).toEpochMilli();
        Session session = authenticatedSession(expiry);

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/api/me").cookie(cookie(session)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(1))
                    .andExpect(jsonPath("$.email").value("user@example.com"))
                    .andExpect(jsonPath("$.name").value("홍길동"))
                    .andExpect(result -> assertThat(Instant.parse(JsonPath.read(
                            result.getResponse().getContentAsString(), "$.sessionExpiresAt")))
                            .isEqualTo(Instant.ofEpochMilli(expiry)));
        }
        Session stored = sessionRepository.findById(session.getId());
        assertThat((Long) stored.getAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE))
                .isEqualTo(expiry);
    }

    @Test
    void includesNullEmailAndName() throws Exception {
        stubUser(null, null);
        Session session = authenticatedSession(Instant.now().plusSeconds(3600).toEpochMilli());
        mockMvc.perform(get("/api/me").cookie(cookie(session)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(nullValue()))
                .andExpect(jsonPath("$.name").value(nullValue()));
    }

    @Test
    void missingSessionReturns401() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(userRepository);
    }

    @Test
    void expiredSessionIsDeletedAndReturns401() throws Exception {
        Session session = authenticatedSession(Instant.now().minusSeconds(1).toEpochMilli());
        mockMvc.perform(get("/api/me").cookie(cookie(session)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(sessionRepository.findById(session.getId())).isNull();
        verifyNoInteractions(userRepository);
    }

    @Test
    void missingExpiryReturns401() throws Exception {
        Session session = authenticatedSession(null);
        mockMvc.perform(get("/api/me").cookie(cookie(session)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(userRepository);
    }

    @Test
    void missingInternalUserIdReturns401() throws Exception {
        Session session = authenticatedSession(Instant.now().plusSeconds(3600).toEpochMilli());
        session.removeAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE);
        sessionRepository.save(session);
        mockMvc.perform(get("/api/me").cookie(cookie(session)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(userRepository);
    }

    @Test
    void deletedUserReturns401() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.empty());
        Session session = authenticatedSession(Instant.now().plusSeconds(3600).toEpochMilli());
        mockMvc.perform(get("/api/me").cookie(cookie(session)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void openApiIncludesInterfaceDocumentationAndResponseSchema() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/me'].get.operationId").value("getMe"))
                .andExpect(jsonPath("$.paths['/api/me'].get.responses['200'].content['application/json'].schema['$ref']")
                        .value("#/components/schemas/MeResponse"))
                .andExpect(jsonPath("$.paths['/api/me'].get.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.parameters").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.MeResponse.properties.sessionExpiresAt.format")
                        .value("date-time"));
    }

    private void stubUser(String email, String name) {
        User user = User.create(email, name, Instant.now());
        ReflectionTestUtils.setField(user, "id", 1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
    }

    private Session authenticatedSession(Long expiry) {
        Session session = sessionRepository.createSession();
        session.setAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE, 1L);
        if (expiry != null) {
            session.setAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE, expiry);
        }
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "test-user", null, AuthorityUtils.createAuthorityList("ROLE_USER"));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(authentication));
        sessionRepository.save(session);
        sessionIds.add(session.getId());
        return session;
    }

    private Cookie cookie(Session session) {
        return new Cookie("SESSION", Base64.getEncoder()
                .encodeToString(session.getId().getBytes(StandardCharsets.UTF_8)));
    }
}
