package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.subscriptions.domain.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionJpaRepository extends JpaRepository<Subscription, UUID> {

    Optional<Subscription> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query("select s from Subscription s where s.tenantId = :tenantId and s.status = com.nexsys.marketplace.subscriptions.domain.SubscriptionStatus.PROVISIONING "
            + "and s.nextProvisioningAttemptAt is not null and s.nextProvisioningAttemptAt <= :now order by s.nextProvisioningAttemptAt")
    List<Subscription> findProvisioningDue(@Param("tenantId") UUID tenantId, @Param("now") Instant now,
                                           org.springframework.data.domain.Pageable limit);

    @Query("select s from Subscription s where s.tenantId = :tenantId and s.status = com.nexsys.marketplace.subscriptions.domain.SubscriptionStatus.ACTIVE "
            + "and s.autoRenew = true and s.endDate <= :limitDate order by s.endDate")
    List<Subscription> findAutoRenewDue(@Param("tenantId") UUID tenantId, @Param("limitDate") LocalDate limitDate);

    List<Subscription> findByTenantIdAndStatus(UUID tenantId,
                                               com.nexsys.marketplace.subscriptions.domain.SubscriptionStatus status);
}
