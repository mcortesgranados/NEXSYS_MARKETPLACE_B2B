package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.EquivalenceType;
import com.nexsys.marketplace.catalog.domain.ProductEquivalence;
import com.nexsys.marketplace.catalog.domain.ProductEquivalenceRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link ProductEquivalenceRepository} (WF-10). */
@Repository
public class JpaProductEquivalenceRepositoryAdapter implements ProductEquivalenceRepository {

    private final ProductEquivalenceJpaRepository jpa;

    public JpaProductEquivalenceRepositoryAdapter(ProductEquivalenceJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ProductEquivalence save(ProductEquivalence equivalence) {
        return jpa.saveAndFlush(equivalence);
    }

    @Override
    public List<ProductEquivalence> findBySkuId(UUID tenantId, UUID skuId) {
        return jpa.findByTenantIdAndSkuIdOrderByCreatedAtAsc(tenantId, skuId);
    }

    @Override
    public boolean exists(UUID tenantId, UUID skuId, UUID equivalentSkuId, EquivalenceType type) {
        return jpa.existsByTenantIdAndSkuIdAndEquivalentSkuIdAndType(tenantId, skuId, equivalentSkuId, type);
    }
}
