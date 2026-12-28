package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.Subscription;
import com.nexsys.marketplace.subscriptions.domain.SubscriptionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaSubscriptionRepositoryAdapter implements SubscriptionRepository {

    private final SubscriptionJpaRepository jpa;

    public JpaSubscriptionRepositoryAdapter(SubscriptionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Subscription> findById(UUID id) {
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public Subscription save(Subscription subscription) {
        return jpa.save(subscription);
    }

    @Override
    public Subscription saveAndFlush(Subscription subscription) {
        return jpa.saveAndFlush(subscription);
    }

    @Override
    public List<Subscription> findProvisioningDue(Instant now, int limit) {
        return jpa.findProvisioningDue(TenantContextHolder.require(), now, PageRequest.of(0, limit));
    }

    @Override
    public List<Subscription> findAutoRenewDue(LocalDate limitDate) {
        return jpa.findAutoRenewDue(TenantContextHolder.require(), limitDate);
    }
}
