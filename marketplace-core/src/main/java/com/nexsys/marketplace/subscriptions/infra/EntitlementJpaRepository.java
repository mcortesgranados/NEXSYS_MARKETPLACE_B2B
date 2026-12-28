package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.subscriptions.domain.Entitlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EntitlementJpaRepository extends JpaRepository<Entitlement, UUID> {

    Optional<Entitlement> findByTenantIdAndSubscriptionId(UUID tenantId, UUID subscriptionId);

    Optional<Entitlement> findByTenantIdAndManufacturerEntitlementId(UUID tenantId, String manufacturerEntitlementId);
}
