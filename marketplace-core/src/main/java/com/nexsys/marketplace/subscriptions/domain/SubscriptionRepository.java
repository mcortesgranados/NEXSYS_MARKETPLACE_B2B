package com.nexsys.marketplace.subscriptions.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Subscription}; el adaptador JPA vive en {@code subscriptions.infra}. */
public interface SubscriptionRepository {

    Optional<Subscription> findById(UUID id);

    Subscription save(Subscription subscription);

    Subscription saveAndFlush(Subscription subscription);

    /** Suscripciones en PROVISIONING cuyo proximo intento ya vencio (job de reintentos de WF-37). */
    List<Subscription> findProvisioningDue(Instant now, int limit);

    /** Suscripciones ACTIVE con renovacion automatica que vencen hasta {@code limitDate} (job renewal-due). */
    List<Subscription> findAutoRenewDue(LocalDate limitDate);
}
