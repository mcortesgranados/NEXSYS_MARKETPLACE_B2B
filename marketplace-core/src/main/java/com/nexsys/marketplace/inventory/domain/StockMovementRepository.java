package com.nexsys.marketplace.inventory.domain;

import java.util.List;
import java.util.UUID;

public interface StockMovementRepository {

    StockMovement save(StockMovement movement);

    List<StockMovement> findByTenantIdAndStockItemIdOrderByCreatedAtAsc(UUID tenantId, UUID stockItemId);

    /** Suma de deltas sobre on_hand (IN, OUT, ADJUST, RETURN) del item; debe igualar {@code on_hand}. */
    long sumOnHandDelta(UUID tenantId, UUID stockItemId);
}
