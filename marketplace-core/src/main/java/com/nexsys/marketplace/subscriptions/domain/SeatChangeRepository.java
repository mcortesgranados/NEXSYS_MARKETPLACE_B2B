package com.nexsys.marketplace.subscriptions.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link SeatChange}. */
public interface SeatChangeRepository {

    /** Busca el cambio por el id de solicitud del cliente (idempotencia del cambio de asientos). */
    Optional<SeatChange> findBySeatChangeId(UUID subscriptionId, UUID seatChangeId);

    List<SeatChange> findBySubscriptionId(UUID subscriptionId);

    SeatChange save(SeatChange seatChange);
}
