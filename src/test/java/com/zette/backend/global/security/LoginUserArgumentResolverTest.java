package com.zette.backend.global.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class LoginUserArgumentResolverTest {

    @Test
    void injectsConfiguredLocalUserId() throws Exception {
        mockMvcWithLocalUser(1L).perform(get("/test/me"))
                .andExpect(status().isOk())
                .andExpect(content().string("1"));
    }

    @Test
    void anotherLocalUserIdCanBeUsedForOwnershipTests() throws Exception {
        mockMvcWithLocalUser(2L).perform(get("/test/me"))
                .andExpect(content().string("2"));
    }

    @Test
    void withoutLocalUserReturnsUnauthenticated() throws Exception {
        mockMvcWithLocalUser(null).perform(get("/test/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private MockMvc mockMvcWithLocalUser(Long localUserId) {
        return MockMvcBuilders.standaloneSetup(new TestController())
                .setCustomArgumentResolvers(new LoginUserArgumentResolver(localUserId))
                .setControllerAdvice(new GlobalExceptionHandler())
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
