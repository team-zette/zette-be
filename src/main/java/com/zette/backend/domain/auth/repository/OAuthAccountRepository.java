package com.zette.backend.domain.auth.repository;

import com.zette.backend.domain.auth.entity.OAuthAccount;
import com.zette.backend.domain.auth.entity.OAuthProvider;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OAuthAccountRepository extends JpaRepository<OAuthAccount, Long> {

    Optional<OAuthAccount> findByProviderAndProviderUserId(OAuthProvider provider, String providerUserId);

    @Query("select a.providerUserId from OAuthAccount a where a.userId = :userId")
    List<String> findProviderUserIdsByUserId(Long userId);
}
