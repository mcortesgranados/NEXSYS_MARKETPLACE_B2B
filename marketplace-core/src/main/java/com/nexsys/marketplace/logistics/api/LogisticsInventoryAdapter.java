package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.inventory.api.InventoryReservationFacade;
import com.nexsys.marketplace.inventory.api.InventoryStockFacade;
import com.nexsys.marketplace.logistics.domain.InventoryLogisticsPort;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Adaptador de {@link InventoryLogisticsPort} sobre las fachadas publicas de inventario (PKG-02). */
@Component
public class LogisticsInventoryAdapter implements InventoryLogisticsPort {

    private final InventoryReservationFacade reservations;
    private final InventoryStockFacade stock;

    public LogisticsInventoryAdapter(InventoryReservationFacade reservations, InventoryStockFacade stock) {
        this.reservations = reservations;
        this.stock = stock;
    }

    @Override
    public void confirmReservation(UUID reservationId) {
        reservations.confirm(reservationId);
    }

    @Override
    public boolean isReservationConfirmed(UUID reservationId) {
        return reservations.isConfirmed(reservationId);
    }

    @Override
    public Optional<UUID> reservationNodeId(UUID reservationId) {
        return reservations.nodeOf(reservationId);
    }

    @Override
    public void consumeReservation(UUID reservationId, int quantity, String referenceType, UUID referenceId,
                                   UUID actorId) {
        reservations.consume(reservationId, quantity, referenceType, referenceId, actorId);
    }

    @Override
    public void returnStock(UUID nodeId, UUID skuId, int quantity, String reason, String referenceType,
                            UUID referenceId, UUID actorId) {
        stock.returnStock(nodeId, skuId, quantity, reason, referenceType, referenceId, actorId);
    }
}
