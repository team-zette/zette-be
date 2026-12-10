package com.zette.backend.global.security;

import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.admin.service.UserActivityService;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.web.servlet.HandlerInterceptor;

/** 세션에 저장된 사용자의 최신 계정 상태를 보호 API 요청마다 확인한다. */
@Component
@ConditionalOnBean({UserRepository.class, UserActivityService.class})
public class ActiveUserInterceptor implements HandlerInterceptor {

    private final UserRepository userRepository;
    private final UserActivityService userActivityService;

    public ActiveUserInterceptor(UserRepository userRepository, UserActivityService userActivityService) {
        this.userRepository = userRepository;
        this.userActivityService = userActivityService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return true;
        }
        Object userId = session.getAttribute(SessionSecurityConstants.USER_ID_ATTRIBUTE);
        if (!(userId instanceof Number number)) {
            return true;
        }
        if (request.getRequestURI().equals("/api/auth/logout")) {
            return true;
        }
        User user = userRepository.findById(number.longValue())
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED));
        if (!user.isActive()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }
        userActivityService.record(number.longValue(), Instant.now());
        return true;
    }
}
