package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.Entitlement;
import com.nexsys.marketplace.subscriptions.domain.EntitlementRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaEntitlementRepositoryAdapter implements EntitlementRepository {

    private final EntitlementJpaRepository jpa;

    public JpaEntitlementRepositoryAdapter(EntitlementJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Entitlement> findBySubscriptionId(UUID subscriptionId) {
        return jpa.findByTenantIdAndSubscriptionId(TenantContextHolder.require(), subscriptionId);
    }

    @Override
    public Optional<Entitlement> findByManufacturerEntitlementId(String manufacturerEntitlementId) {
        return jpa.findByTenantIdAndManufacturerEntitlementId(TenantContextHolder.require(), manufacturerEntitlementId);
    }

    @Override
    public Entitlement save(Entitlement entitlement) {
        return jpa.save(entitlement);
    }

    @Override
    public Entitlement saveAndFlush(Entitlement entitlement) {
        return jpa.saveAndFlush(entitlement);
    }
}
