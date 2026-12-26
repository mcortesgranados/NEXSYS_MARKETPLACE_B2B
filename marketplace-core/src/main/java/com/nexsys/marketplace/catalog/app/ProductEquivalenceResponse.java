package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.ProductEquivalence;

import java.util.UUID;

/** Vista HTTP de una equivalencia entre SKU (WF-10). */
public record ProductEquivalenceResponse(UUID id, UUID skuId, UUID equivalentSkuId, String type) {

    public static ProductEquivalenceResponse from(ProductEquivalence equivalence) {
        return new ProductEquivalenceResponse(equivalence.getId(), equivalence.getSkuId(),
                equivalence.getEquivalentSkuId(), equivalence.getType().name());
    }
}
