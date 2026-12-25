package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de reserva de inventario. Lo implementa {@code inventory} cuando exista E6/E7 (reserva por
 * {@code UPDATE} condicional + {@code CHECK}); en este corte hay un stub documentado en
 * {@code ordering.infra}.
 */
public interface StockReservationPort {

    /** Intenta reservar; devuelve el id de la reserva o vacio si no hay ATP. */
    Optional<UUID> reserve(UUID tenantId, UUID orderLineId, UUID skuId, int quantity);

    /** Libera una reserva confirmada o en espera; debe ser idempotente. */
    void release(UUID tenantId, UUID reservationId);
}
