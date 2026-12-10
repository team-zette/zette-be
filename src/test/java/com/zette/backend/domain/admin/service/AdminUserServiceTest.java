package com.zette.backend.domain.admin.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.admin.dto.request.UpdateUserStatusRequest;
import com.zette.backend.domain.admin.exception.AdminErrorCode;
import com.zette.backend.domain.admin.repository.UserStatusHistoryRepository;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.entity.UserRole;
import com.zette.backend.domain.member.entity.UserStatus;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.domain.member.service.UserSessionRevocationService;
import com.zette.backend.global.exception.BusinessException;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserStatusHistoryRepository historyRepository;

    @Mock
    private UserSessionRevocationService sessionRevocationService;

    @InjectMocks
    private AdminUserService service;

    @Test
    void rejectsSuspendingTheLastActiveAdmin() {
        User admin = User.create("admin@example.com", "관리자", Instant.parse("2026-12-09T01:00:00Z"));
        ReflectionTestUtils.setField(admin, "id", 1L);
        ReflectionTestUtils.setField(admin, "role", UserRole.ADMIN);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.countByRoleAndStatus(UserRole.ADMIN, UserStatus.ACTIVE)).thenReturn(1L);

        assertThatThrownBy(() -> service.updateUserStatus(
                1L, 1L, new UpdateUserStatusRequest(UserStatus.SUSPENDED, "운영 정책 위반")))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).errorCode())
                .isEqualTo(AdminErrorCode.LAST_ADMIN_CANNOT_BE_SUSPENDED);
    }
}
