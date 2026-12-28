package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.subscriptions.domain.Entitlement;

import java.time.Instant;
import java.util.UUID;

public record EntitlementResponse(
        UUID id,
        UUID subscriptionId,
        String manufacturerEntitlementId,
        int seats,
        String status,
        Instant activatedAt,
        Instant expiresAt,
        Instant createdAt,
        Instant updatedAt
) {

    public static EntitlementResponse from(Entitlement entitlement) {
        return new EntitlementResponse(entitlement.getId(), entitlement.getSubscriptionId(),
                entitlement.getManufacturerEntitlementId(), entitlement.getSeats(), entitlement.getStatus().name(),
                entitlement.getActivatedAt(), entitlement.getExpiresAt(), entitlement.getCreatedAt(),
                entitlement.getUpdatedAt());
    }
}
