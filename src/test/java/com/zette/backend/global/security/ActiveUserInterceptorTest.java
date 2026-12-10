package com.zette.backend.global.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zette.backend.domain.admin.service.UserActivityService;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.entity.UserStatus;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(MockitoExtension.class)
class ActiveUserInterceptorTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserActivityService userActivityService;

    @Test
    void recordsActivityForActiveUser() throws Exception {
        User user = User.create("user@example.com", "홍길동", Instant.parse("2026-12-09T01:00:00Z"));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        MockHttpServletRequest request = authenticatedRequest("/api/me");
        HttpServletResponse response = new MockHttpServletResponse();

        assertThat(new ActiveUserInterceptor(userRepository, userActivityService)
                .preHandle(request, response, new Object())).isTrue();

        verify(userActivityService).record(org.mockito.ArgumentMatchers.eq(1L),
                org.mockito.ArgumentMatchers.any(Instant.class));
    }

    @Test
    void rejectsSuspendedUser() {
        User user = User.create("user@example.com", "홍길동", Instant.parse("2026-12-09T01:00:00Z"));
        user.changeStatus(UserStatus.SUSPENDED, Instant.parse("2026-12-09T02:00:00Z"));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> new ActiveUserInterceptor(userRepository, userActivityService)
                .preHandle(authenticatedRequest("/api/me"), new MockHttpServletResponse(), new Object()))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).errorCode())
                .isEqualTo(CommonErrorCode.FORBIDDEN);
    }

    private MockHttpServletRequest authenticatedRequest(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(uri);
        request.getSession().setAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE, 1L);
        return request;
    }
}
