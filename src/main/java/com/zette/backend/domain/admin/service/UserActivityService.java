package com.zette.backend.domain.admin.service;

import com.zette.backend.domain.admin.repository.UserDailyActivityRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserActivityService {

    private static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");

    private final UserDailyActivityRepository activityRepository;

    public UserActivityService(UserDailyActivityRepository activityRepository) {
        this.activityRepository = activityRepository;
    }

    @Transactional
    public void record(Long userId, Instant now) {
        LocalDate activityDate = now.atZone(SERVICE_TIME_ZONE).toLocalDate();
        activityRepository.insertIfAbsent(userId, activityDate, now);
    }
}
