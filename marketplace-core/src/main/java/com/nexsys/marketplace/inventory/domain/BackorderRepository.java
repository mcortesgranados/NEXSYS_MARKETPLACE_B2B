package com.nexsys.marketplace.inventory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BackorderRepository {

    Backorder save(Backorder backorder);

    Optional<Backorder> findByTenantIdAndOrderLineIdAndStatus(UUID tenantId, UUID orderLineId, Backorder.Status status);

    List<Backorder> findByTenantIdAndOrderIdAndStatus(UUID tenantId, UUID orderId, Backorder.Status status);
}
