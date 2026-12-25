package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.ApiCredential;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ApiCredentialJpaRepository extends JpaRepository<ApiCredential, UUID> {

    Optional<ApiCredential> findByTenantIdAndId(UUID tenantId, UUID id);
}
