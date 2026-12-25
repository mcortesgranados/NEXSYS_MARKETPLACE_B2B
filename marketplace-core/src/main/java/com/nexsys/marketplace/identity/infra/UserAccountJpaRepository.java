package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface UserAccountJpaRepository extends JpaRepository<UserAccount, UUID> {

    Optional<UserAccount> findByTenantIdAndIdpSubject(UUID tenantId, String idpSubject);

    Optional<UserAccount> findByTenantIdAndId(UUID tenantId, UUID id);

    boolean existsByTenantIdAndEmail(UUID tenantId, String email);
}
