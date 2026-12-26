package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Bundle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface BundleJpaRepository extends JpaRepository<Bundle, UUID> {

    Optional<Bundle> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Bundle> findByTenantIdAndProductIdOrderByNameAsc(UUID tenantId, UUID productId);
}
