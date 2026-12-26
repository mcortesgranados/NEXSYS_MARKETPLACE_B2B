package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Bundle} (WF-10). */
public interface BundleRepository {

    Bundle save(Bundle bundle);

    Optional<Bundle> findById(UUID tenantId, UUID id);

    List<Bundle> findByProductId(UUID tenantId, UUID productId);

    /** Aristas producto → producto de todos los bundles del tenant, para {@link BundleGraph}. */
    List<BundleEdge> edges(UUID tenantId);
}
