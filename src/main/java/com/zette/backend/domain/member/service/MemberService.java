package com.zette.backend.domain.member.service;

import com.zette.backend.domain.member.dto.response.MeResponse;
import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.repository.UserRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MemberService {

    private static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");

    private final UserRepository userRepository;

    public MemberService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public MeResponse getMe(Long userId, Instant sessionExpiresAt) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED));
        return new MeResponse(user.getId(), user.getEmail(), user.getName(),
                user.getRole(),
                sessionExpiresAt.truncatedTo(ChronoUnit.SECONDS).atZone(SERVICE_TIME_ZONE).toOffsetDateTime());
    }
}
