package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface CommitmentConsumptionJpaRepository extends JpaRepository<CommitmentConsumption, UUID> {

    boolean existsByTenantIdAndSubscriptionIdAndPeriodStart(UUID tenantId, UUID subscriptionId, LocalDate periodStart);

    List<CommitmentConsumption> findByTenantIdAndSubscriptionIdOrderByPeriodStartAsc(UUID tenantId, UUID subscriptionId);
}
