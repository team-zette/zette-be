package com.zette.backend.domain.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zette.backend.domain.admin.dto.request.UpdateUserStatusRequest;
import com.zette.backend.domain.admin.dto.response.AdminUserListResponse;
import com.zette.backend.domain.admin.dto.response.AdminUserResponse;
import com.zette.backend.domain.admin.dto.response.UpdateUserStatusResponse;
import com.zette.backend.domain.admin.exception.AdminErrorCode;
import com.zette.backend.domain.admin.service.AdminUserService;
import com.zette.backend.domain.member.entity.UserStatus;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.support.MockMvcTestSecurityConfig;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@ActiveProfiles("local")
@WebMvcTest(AdminUserController.class)
@Import(MockMvcTestSecurityConfig.class)
@ImportAutoConfiguration(exclude = OAuth2ClientWebSecurityAutoConfiguration.class)
class AdminUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminUserService adminUserService;

    @Test
    void listsUsersWithFilterAndPagination() throws Exception {
        when(adminUserService.getUsers(1L, 1, 10, UserStatus.SUSPENDED, "admin@example.com"))
                .thenReturn(new AdminUserListResponse(
                        List.of(new AdminUserResponse(
                                7L, "admin@example.com", UserStatus.SUSPENDED,
                                OffsetDateTime.parse("2026-11-03T10:00:00+09:00"))),
                        1, 10, 11, new AdminUserListResponse.StatusCounts(10, 1)));

        mockMvc.perform(get("/api/admin/users")
                        .param("page", "1")
                        .param("size", "10")
                        .param("status", "SUSPENDED")
                        .param("email", "admin@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].userId").value(7))
                .andExpect(jsonPath("$.items[0].email").value("admin@example.com"))
                .andExpect(jsonPath("$.items[0].status").value("SUSPENDED"))
                .andExpect(jsonPath("$.statusCounts.active").value(10))
                .andExpect(jsonPath("$.statusCounts.suspended").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11));
    }

    @Test
    void changesUserStatusWithCsrf() throws Exception {
        when(adminUserService.updateUserStatus(eq(1L), eq(7L), any(UpdateUserStatusRequest.class)))
                .thenReturn(new UpdateUserStatusResponse(
                        7L, UserStatus.SUSPENDED, OffsetDateTime.parse("2026-11-03T10:00:00+09:00")));

        mockMvc.perform(patch("/api/admin/users/7")
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"운영 정책 위반\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(7))
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        verify(adminUserService).updateUserStatus(eq(1L), eq(7L), any(UpdateUserStatusRequest.class));
    }

    @Test
    void invalidStatusChangeBodyReturns400() throws Exception {
        mockMvc.perform(patch("/api/admin/users/7")
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(adminUserService);
    }

    @Test
    void generalUserIsForbidden() throws Exception {
        when(adminUserService.getUsers(1L, 0, 20, null, null))
                .thenThrow(new BusinessException(CommonErrorCode.FORBIDDEN));

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void lastAdminCannotBeSuspended() throws Exception {
        when(adminUserService.updateUserStatus(eq(1L), eq(1L), any(UpdateUserStatusRequest.class)))
                .thenThrow(new BusinessException(AdminErrorCode.LAST_ADMIN_CANNOT_BE_SUSPENDED));

        mockMvc.perform(patch("/api/admin/users/1")
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"운영 정책 위반\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMIN_CANNOT_BE_SUSPENDED"));
    }
}
