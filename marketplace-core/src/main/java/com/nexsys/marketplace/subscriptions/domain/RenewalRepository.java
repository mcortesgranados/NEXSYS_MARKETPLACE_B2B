package com.nexsys.marketplace.subscriptions.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Renewal}. */
public interface RenewalRepository {

    Optional<Renewal> findById(UUID id);

    Optional<Renewal> findBySubscriptionIdAndDueDate(UUID subscriptionId, LocalDate dueDate);

    List<Renewal> findBySubscriptionId(UUID subscriptionId);

    Renewal save(Renewal renewal);

    Renewal saveAndFlush(Renewal renewal);
}
