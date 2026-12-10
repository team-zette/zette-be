package com.zette.backend.domain.member.repository;

import com.zette.backend.domain.member.entity.User;
import com.zette.backend.domain.member.entity.UserRole;
import com.zette.backend.domain.member.entity.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Page<User> findAllByStatus(UserStatus status, Pageable pageable);

    Page<User> findAllByEmailContainingIgnoreCase(String email, Pageable pageable);

    Page<User> findAllByStatusAndEmailContainingIgnoreCase(
            UserStatus status, String email, Pageable pageable);

    long countByStatus(UserStatus status);

    long countByRoleAndStatus(UserRole role, UserStatus status);
}
