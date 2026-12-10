package com.zette.backend.domain.admin.controller;

import com.zette.backend.domain.admin.controller.docs.AdminUserControllerDocs;
import com.zette.backend.domain.admin.dto.request.UpdateUserStatusRequest;
import com.zette.backend.domain.admin.dto.response.AdminUserListResponse;
import com.zette.backend.domain.admin.dto.response.UpdateUserStatusResponse;
import com.zette.backend.domain.admin.service.AdminUserService;
import com.zette.backend.domain.member.entity.UserStatus;
import com.zette.backend.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController implements AdminUserControllerDocs {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @Override
    @GetMapping
    public AdminUserListResponse getUsers(
            @LoginUser Long adminUserId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String email) {
        return adminUserService.getUsers(adminUserId, page, size, status, email);
    }

    @Override
    @PatchMapping("/{userId}")
    public UpdateUserStatusResponse updateUserStatus(
            @LoginUser Long adminUserId,
            @PathVariable Long userId,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        return adminUserService.updateUserStatus(adminUserId, userId, request);
    }
}
