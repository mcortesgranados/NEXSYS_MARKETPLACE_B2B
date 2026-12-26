package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.ProductAttribute;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ProductAttributeJpaRepository extends JpaRepository<ProductAttribute, UUID> {

    Optional<ProductAttribute> findByTenantIdAndId(UUID tenantId, UUID id);

    List<ProductAttribute> findByTenantIdAndCatalogIdOrderByCodeAsc(UUID tenantId, UUID catalogId);

    List<ProductAttribute> findByTenantIdOrderByCodeAsc(UUID tenantId);

    boolean existsByTenantIdAndCatalogIdAndCode(UUID tenantId, UUID catalogId, String code);

    Optional<ProductAttribute> findByTenantIdAndCatalogIdAndCode(UUID tenantId, UUID catalogId, String code);
}
