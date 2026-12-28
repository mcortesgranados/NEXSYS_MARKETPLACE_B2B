package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.Renewal;
import com.nexsys.marketplace.subscriptions.domain.RenewalRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaRenewalRepositoryAdapter implements RenewalRepository {

    private final RenewalJpaRepository jpa;

    public JpaRenewalRepositoryAdapter(RenewalJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Renewal> findById(UUID id) {
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public Optional<Renewal> findBySubscriptionIdAndDueDate(UUID subscriptionId, LocalDate dueDate) {
        return jpa.findByTenantIdAndSubscriptionIdAndDueDate(TenantContextHolder.require(), subscriptionId, dueDate);
    }

    @Override
    public List<Renewal> findBySubscriptionId(UUID subscriptionId) {
        return jpa.findByTenantIdAndSubscriptionIdOrderByDueDateAsc(TenantContextHolder.require(), subscriptionId);
    }

    @Override
    public Renewal save(Renewal renewal) {
        return jpa.save(renewal);
    }

    @Override
    public Renewal saveAndFlush(Renewal renewal) {
        return jpa.saveAndFlush(renewal);
    }
}
