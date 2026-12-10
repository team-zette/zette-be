package com.zette.backend.domain.admin.service;

import com.zette.backend.domain.admin.dto.request.UpdateUserStatusRequest;
import com.zette.backend.domain.admin.dto.response.AdminUserListResponse;
import com.zette.backend.domain.admin.dto.response.AdminUserResponse;
import com.zette.backend.domain.admin.dto.response.AdminUserListResponse.StatusCounts;
import com.zette.backend.domain.admin.dto.response.UpdateUserStatusResponse;
import com.zette.backend.domain.admin.entity.UserStatusHistory;
import com.zette.backend.domain.admin.exception.AdminErrorCode;
import com.zette.backend.domain.admin.repository.UserStatusHistoryRepository;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.entity.UserRole;
import com.zette.backend.domain.member.entity.UserStatus;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.domain.member.service.UserSessionRevocationService;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AdminUserService {

    private static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");

    private final UserRepository userRepository;
    private final UserStatusHistoryRepository historyRepository;
    private final UserSessionRevocationService sessionRevocationService;

    public AdminUserService(
            UserRepository userRepository,
            UserStatusHistoryRepository historyRepository,
            UserSessionRevocationService sessionRevocationService) {
        this.userRepository = userRepository;
        this.historyRepository = historyRepository;
        this.sessionRevocationService = sessionRevocationService;
    }

    public AdminUserListResponse getUsers(Long adminUserId, int page, int size, UserStatus status, String email) {
        requireAdmin(adminUserId);
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
        String normalizedEmail = email == null ? null : email.strip();
        if (normalizedEmail != null && normalizedEmail.isEmpty()) {
            normalizedEmail = null;
        }
        PageRequest pageable = PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<User> users = findUsers(status, normalizedEmail, pageable);
        List<AdminUserResponse> items = users.getContent().stream()
                .map(this::toUserResponse)
                .toList();
        return new AdminUserListResponse(items, page, size, users.getTotalElements(), new StatusCounts(
                userRepository.countByStatus(UserStatus.ACTIVE), userRepository.countByStatus(UserStatus.SUSPENDED)));
    }

    private Page<User> findUsers(UserStatus status, String email, PageRequest pageable) {
        if (status == null && email == null) {
            return userRepository.findAll(pageable);
        }
        if (status == null) {
            return userRepository.findAllByEmailContainingIgnoreCase(email, pageable);
        }
        if (email == null) {
            return userRepository.findAllByStatus(status, pageable);
        }
        return userRepository.findAllByStatusAndEmailContainingIgnoreCase(status, email, pageable);
    }

    @Transactional
    public UpdateUserStatusResponse updateUserStatus(
            Long adminUserId, Long userId, UpdateUserStatusRequest request) {
        requireAdmin(adminUserId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (user.getStatus() != request.status()) {
            preventSuspendingLastAdmin(user, request.status());
            UserStatus previousStatus = user.getStatus();
            user.changeStatus(request.status(), now);
            historyRepository.save(UserStatusHistory.of(
                    userId, adminUserId, previousStatus, request.status(), request.reason().strip(), now));
            if (request.status() == UserStatus.SUSPENDED) {
                sessionRevocationService.revokeAllAfterCommit(userId);
            }
        }
        return new UpdateUserStatusResponse(user.getId(), user.getStatus(), toOffsetDateTime(user.getUpdatedAt()));
    }

    public void requireAdmin(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED));
        if (user.getRole() != UserRole.ADMIN || !user.isActive()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }
    }

    private void preventSuspendingLastAdmin(User user, UserStatus requestedStatus) {
        if (requestedStatus != UserStatus.SUSPENDED
                || user.getRole() != UserRole.ADMIN
                || user.getStatus() != UserStatus.ACTIVE) {
            return;
        }
        if (userRepository.countByRoleAndStatus(UserRole.ADMIN, UserStatus.ACTIVE) <= 1) {
            throw new BusinessException(AdminErrorCode.LAST_ADMIN_CANNOT_BE_SUSPENDED);
        }
    }

    private AdminUserResponse toUserResponse(User user) {
        return new AdminUserResponse(user.getId(), user.getEmail(), user.getStatus(),
                toOffsetDateTime(user.getCreatedAt()));
    }

    private OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant.atZone(SERVICE_TIME_ZONE).toOffsetDateTime();
    }
}
