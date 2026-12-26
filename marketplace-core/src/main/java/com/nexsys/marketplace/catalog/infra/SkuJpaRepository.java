package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Sku;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface SkuJpaRepository extends JpaRepository<Sku, UUID> {

    Optional<Sku> findByTenantIdAndId(UUID tenantId, UUID id);
}
