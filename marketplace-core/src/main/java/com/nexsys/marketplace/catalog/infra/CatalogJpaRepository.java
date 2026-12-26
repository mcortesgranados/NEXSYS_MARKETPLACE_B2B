package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Catalog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface CatalogJpaRepository extends JpaRepository<Catalog, UUID> {

    Optional<Catalog> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Catalog> findByTenantIdOrderByNameAsc(UUID tenantId);

    boolean existsByTenantIdAndName(UUID tenantId, String name);
}
