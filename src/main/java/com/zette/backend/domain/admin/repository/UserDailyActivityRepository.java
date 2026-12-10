package com.zette.backend.domain.admin.repository;

import com.zette.backend.domain.admin.entity.UserDailyActivity;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserDailyActivityRepository extends JpaRepository<UserDailyActivity, Long> {

    @Modifying
    @Query(value = """
            INSERT IGNORE INTO user_daily_activities (user_id, activity_date, created_at)
            VALUES (:userId, :activityDate, :createdAt)
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("userId") Long userId,
            @Param("activityDate") LocalDate activityDate,
            @Param("createdAt") Instant createdAt);

    @Query("select count(distinct activity.userId) from UserDailyActivity activity "
            + "where activity.activityDate between :from and :to")
    long countActiveUsers(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
