package com.nexsys.marketplace.subscriptions.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Entitlement}. */
public interface EntitlementRepository {

    Optional<Entitlement> findBySubscriptionId(UUID subscriptionId);

    Optional<Entitlement> findByManufacturerEntitlementId(String manufacturerEntitlementId);

    Entitlement save(Entitlement entitlement);

    Entitlement saveAndFlush(Entitlement entitlement);
}
