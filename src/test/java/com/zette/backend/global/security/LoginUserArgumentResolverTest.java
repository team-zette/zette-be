package com.zette.backend.global.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class LoginUserArgumentResolverTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void injectsUserIdFromAuthenticatedSession() throws Exception {
        mockMvcWithSession(1L, true).perform(get("/test/me"))
                .andExpect(status().isOk())
                .andExpect(content().string("1"));
    }

    @Test
    void rejectsUnauthenticatedRequest() throws Exception {
        mockMvcWithSession(1L, false).perform(get("/test/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void rejectsAuthenticatedRequestWithoutUserIdInSession() throws Exception {
        mockMvcWithSession(null, true).perform(get("/test/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private MockMvc mockMvcWithSession(Long userId, boolean authenticated) {
        MockHttpSession session = new MockHttpSession();
        if (userId != null) {
            session.setAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE, userId);
        }
        if (authenticated) {
            SecurityContextHolder.getContext().setAuthentication(
                    new TestingAuthenticationToken("google-user", null, "ROLE_USER"));
        }
        return MockMvcBuilders.standaloneSetup(new TestController())
                .setCustomArgumentResolvers(new LoginUserArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .defaultRequest(get("/test/me").session(session))
                .build();
    }

    @RestController
    static class TestController {

        @GetMapping("/test/me")
        String me(@LoginUser Long userId) {
            return String.valueOf(userId);
        }
    }
}
