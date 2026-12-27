package com.nexsys.marketplace.inventory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AvailabilityPromiseRepository {

    AvailabilityPromise save(AvailabilityPromise promise);

    Optional<AvailabilityPromise> findByTenantIdAndSkuIdAndNodeId(UUID tenantId, UUID skuId, UUID nodeId);

    List<AvailabilityPromise> findByTenantIdAndSkuId(UUID tenantId, UUID skuId);
}
