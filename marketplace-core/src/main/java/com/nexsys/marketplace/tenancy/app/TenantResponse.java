package com.nexsys.marketplace.tenancy.app;

import com.nexsys.marketplace.tenancy.domain.Tenant;

import java.time.Instant;
import java.util.UUID;

/** Representacion de lectura de un tenant que la API serializa. */
public record TenantResponse(
        UUID id,
        String code,
        String name,
        String type,
        String status,
        String currency,
        String timezone,
        Instant createdAt
) {

    public static TenantResponse from(Tenant tenant) {
        return new TenantResponse(
                tenant.getId(),
                tenant.getCode(),
                tenant.getName(),
                tenant.getType().name(),
                tenant.getStatus().name(),
                tenant.getCurrency(),
                tenant.getTimezone(),
                tenant.getCreatedAt()
        );
    }
}
