package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.SeatChange;
import com.nexsys.marketplace.subscriptions.domain.SeatChangeRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaSeatChangeRepositoryAdapter implements SeatChangeRepository {

    private final SeatChangeJpaRepository jpa;

    public JpaSeatChangeRepositoryAdapter(SeatChangeJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<SeatChange> findBySeatChangeId(UUID subscriptionId, UUID seatChangeId) {
        return jpa.findByTenantIdAndSubscriptionIdAndSeatChangeId(TenantContextHolder.require(), subscriptionId,
                seatChangeId);
    }

    @Override
    public List<SeatChange> findBySubscriptionId(UUID subscriptionId) {
        return jpa.findByTenantIdAndSubscriptionIdOrderByCreatedAtAsc(TenantContextHolder.require(), subscriptionId);
    }

    @Override
    public SeatChange save(SeatChange seatChange) {
        return jpa.save(seatChange);
    }
}
