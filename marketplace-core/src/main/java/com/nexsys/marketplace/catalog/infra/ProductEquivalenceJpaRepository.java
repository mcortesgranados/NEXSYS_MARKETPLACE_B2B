package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.EquivalenceType;
import com.nexsys.marketplace.catalog.domain.ProductEquivalence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ProductEquivalenceJpaRepository extends JpaRepository<ProductEquivalence, UUID> {

    List<ProductEquivalence> findByTenantIdAndSkuIdOrderByCreatedAtAsc(UUID tenantId, UUID skuId);

    boolean existsByTenantIdAndSkuIdAndEquivalentSkuIdAndType(UUID tenantId, UUID skuId, UUID equivalentSkuId,
                                                               EquivalenceType type);
}
