package com.nexsys.marketplace.catalog.domain;

import java.util.UUID;

/** Arista del grafo de bundles: el producto {@code fromProductId} contiene un SKU del producto {@code toProductId}. */
public record BundleEdge(UUID fromProductId, UUID toProductId) {
}
