package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.Supplier;

import java.time.Instant;
import java.util.UUID;

/** Vista interna de un proveedor (WF-06); nunca se devuelve al reseller. */
public record SupplierResponse(
        UUID id,
        String code,
        String legalName,
        String type,
        String status,
        String country,
        String taxId,
        Instant createdAt,
        Instant deactivatedAt) {

    public static SupplierResponse from(Supplier supplier) {
        return new SupplierResponse(supplier.getId(), supplier.getCode(), supplier.getLegalName(),
                supplier.getType().name(), supplier.getStatus().name(), supplier.getCountry(), supplier.getTaxId(),
                supplier.getCreatedAt(), supplier.getDeactivatedAt());
    }
}

