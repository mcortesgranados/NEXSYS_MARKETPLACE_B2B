package com.nexsys.marketplace.ordering.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link PurchaseOrder} (WF-28); el adaptador JPA vive en {@code ordering.infra}. */
public interface PurchaseOrderRepository {

    PurchaseOrder save(PurchaseOrder order);

    Optional<PurchaseOrder> findById(UUID id);

    List<PurchaseOrder> findByTenantId(UUID tenantId);

    List<PurchaseOrder> findByOrderId(UUID tenantId, UUID orderId);

    long countByTenantId(UUID tenantId);
}
