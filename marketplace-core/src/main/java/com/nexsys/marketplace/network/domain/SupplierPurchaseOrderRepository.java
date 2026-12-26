package com.nexsys.marketplace.network.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de ordenes a proveedor (WF-06). */
public interface SupplierPurchaseOrderRepository {

    SupplierPurchaseOrder save(SupplierPurchaseOrder purchaseOrder);

    Optional<SupplierPurchaseOrder> findById(UUID tenantId, UUID id);
}
