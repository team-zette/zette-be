package com.zette.backend.domain.admin.repository;

import com.zette.backend.domain.admin.entity.UserStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserStatusHistoryRepository extends JpaRepository<UserStatusHistory, Long> {
}
