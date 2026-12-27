package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.inventory.api.InventoryReservationFacade;
import com.nexsys.marketplace.ordering.domain.StockReservationPort;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador real de {@link StockReservationPort} (WF-20): delega en la fachada publica del contexto de
 * inventario ({@code inventory.api}). Sustituye al stub de WF-26; la reserva es un UPDATE condicional y
 * la liberacion es idempotente.
 */
@Component
public class InventoryStockReservationAdapter implements StockReservationPort {

    private final InventoryReservationFacade inventory;

    public InventoryStockReservationAdapter(InventoryReservationFacade inventory) {
        this.inventory = inventory;
    }

    @Override
    public Optional<UUID> reserve(UUID tenantId, UUID orderLineId, UUID skuId, int quantity) {
        return inventory.hold(orderLineId, skuId, quantity);
    }

    @Override
    public void release(UUID tenantId, UUID reservationId) {
        inventory.release(reservationId);
    }
}
