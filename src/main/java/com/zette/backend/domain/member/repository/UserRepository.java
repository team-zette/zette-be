package com.zette.backend.domain.member.repository;

import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.entity.UserRole;
import com.zette.backend.domain.member.entity.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Page<User> findAllByStatus(UserStatus status, Pageable pageable);

    long countByRoleAndStatus(UserRole role, UserStatus status);
}
