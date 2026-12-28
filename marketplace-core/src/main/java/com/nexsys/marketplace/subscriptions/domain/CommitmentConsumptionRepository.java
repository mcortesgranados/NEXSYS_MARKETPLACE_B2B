package com.nexsys.marketplace.subscriptions.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de {@link CommitmentConsumption}. */
public interface CommitmentConsumptionRepository {

    boolean existsByPeriodStart(UUID subscriptionId, LocalDate periodStart);

    CommitmentConsumption save(CommitmentConsumption consumption);

    List<CommitmentConsumption> findBySubscriptionId(UUID subscriptionId);
}
