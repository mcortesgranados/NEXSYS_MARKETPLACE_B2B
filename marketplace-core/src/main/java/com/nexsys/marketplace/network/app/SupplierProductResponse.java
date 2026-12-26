package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.SupplierProduct;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Vista interna de un producto de proveedor, con costo y lead time (WF-06); solo para roles internos. */
public record SupplierProductResponse(
        UUID id,
        UUID supplierId,
        String supplierSku,
        String name,
        BigDecimal unitCost,
        String currency,
        int leadTimeDays,
        int minimumQuantity,
        String status,
        Instant createdAt) {

    public static SupplierProductResponse from(SupplierProduct product) {
        return new SupplierProductResponse(product.getId(), product.getSupplierId(), product.getSupplierSku(),
                product.getName(), product.getUnitCost(), product.getCurrency(), product.getLeadTimeDays(),
                product.getMinimumQuantity(), product.getStatus().name(), product.getCreatedAt());
    }
}

