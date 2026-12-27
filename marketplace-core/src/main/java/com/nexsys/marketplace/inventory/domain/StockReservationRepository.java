package com.nexsys.marketplace.inventory.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository {

    StockReservation save(StockReservation reservation);

    Optional<StockReservation> findById(UUID id);

    Optional<StockReservation> findByTenantIdAndOrderLineIdAndStatusIn(UUID tenantId, UUID orderLineId,
                                                                       List<StockReservation.Status> statuses);

    /** Lote de reservas HELD vencidas con {@code FOR UPDATE SKIP LOCKED} (dos instancias no repiten). */
    List<StockReservation> lockExpiredHeld(Instant now, int limit);
}
