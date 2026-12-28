package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.subscriptions.domain.Renewal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RenewalJpaRepository extends JpaRepository<Renewal, UUID> {

    Optional<Renewal> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Renewal> findByTenantIdAndSubscriptionIdAndDueDate(UUID tenantId, UUID subscriptionId, LocalDate dueDate);

    List<Renewal> findByTenantIdAndSubscriptionIdOrderByDueDateAsc(UUID tenantId, UUID subscriptionId);
}
