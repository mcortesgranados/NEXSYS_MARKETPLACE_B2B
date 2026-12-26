package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.SupplierPurchaseOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Vista HTTP de una orden a proveedor (WF-06). */
public record SupplierPurchaseOrderResponse(
        UUID id,
        UUID supplierId,
        UUID orderId,
        String status,
        String currency,
        BigDecimal total,
        LocalDate requestedDate,
        String externalRef,
        Instant createdAt) {

    public static SupplierPurchaseOrderResponse from(SupplierPurchaseOrder purchaseOrder) {
        return new SupplierPurchaseOrderResponse(purchaseOrder.getId(), purchaseOrder.getSupplierId(),
                purchaseOrder.getOrderId(), purchaseOrder.getStatus().name(), purchaseOrder.getCurrency(),
                purchaseOrder.getTotal(), purchaseOrder.getRequestedDate(), purchaseOrder.getExternalRef(),
                purchaseOrder.getCreatedAt());
    }
}

