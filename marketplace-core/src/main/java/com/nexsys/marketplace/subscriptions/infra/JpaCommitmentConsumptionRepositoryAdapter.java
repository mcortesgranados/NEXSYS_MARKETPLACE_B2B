package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumption;
import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumptionRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public class JpaCommitmentConsumptionRepositoryAdapter implements CommitmentConsumptionRepository {

    private final CommitmentConsumptionJpaRepository jpa;

    public JpaCommitmentConsumptionRepositoryAdapter(CommitmentConsumptionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public boolean existsByPeriodStart(UUID subscriptionId, LocalDate periodStart) {
        return jpa.existsByTenantIdAndSubscriptionIdAndPeriodStart(TenantContextHolder.require(), subscriptionId,
                periodStart);
    }

    @Override
    public CommitmentConsumption save(CommitmentConsumption consumption) {
        return jpa.save(consumption);
    }

    @Override
    public List<CommitmentConsumption> findBySubscriptionId(UUID subscriptionId) {
        return jpa.findByTenantIdAndSubscriptionIdOrderByPeriodStartAsc(TenantContextHolder.require(), subscriptionId);
    }
}
