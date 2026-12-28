package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.subscriptions.domain.SeatChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SeatChangeJpaRepository extends JpaRepository<SeatChange, UUID> {

    Optional<SeatChange> findByTenantIdAndSubscriptionIdAndSeatChangeId(UUID tenantId, UUID subscriptionId,
                                                                        UUID seatChangeId);

    List<SeatChange> findByTenantIdAndSubscriptionIdOrderByCreatedAtAsc(UUID tenantId, UUID subscriptionId);
}
