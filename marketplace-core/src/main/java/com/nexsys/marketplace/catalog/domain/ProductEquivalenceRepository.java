package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de {@link ProductEquivalence} (WF-10). */
public interface ProductEquivalenceRepository {

    ProductEquivalence save(ProductEquivalence equivalence);

    List<ProductEquivalence> findBySkuId(UUID tenantId, UUID skuId);

    boolean exists(UUID tenantId, UUID skuId, UUID equivalentSkuId, EquivalenceType type);
}
