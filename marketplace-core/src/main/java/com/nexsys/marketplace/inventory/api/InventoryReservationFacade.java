package com.nexsys.marketplace.inventory.api;

import com.nexsys.marketplace.inventory.app.StockReservationService;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Fachada del contexto de inventario para Ordering (PKG-02: solo se usa el paquete {@code api} de otro
 * contexto). {@code ordering.infra.InventoryStockReservationAdapter} la consume para implementar
 * {@code StockReservationPort}; tambien expone el barrido de vencimiento para los jobs.
 */
@Component
public class InventoryReservationFacade {

    private final StockReservationService reservations;

    public InventoryReservationFacade(StockReservationService reservations) {
        this.reservations = reservations;
    }

    /** Reserva para una linea de orden; vacio si no hay ATP (Ordering decide backorder o rechazo). */
    public Optional<UUID> hold(UUID orderLineId, UUID skuId, int quantity) {
        return reservations.hold(null, orderLineId, skuId, quantity, null)
                .map(reservation -> reservation.getId());
    }

    /** Libera una reserva; idempotente. */
    public void release(UUID reservationId) {
        reservations.release(reservationId);
    }

    /** Confirma una reserva {@code HELD} (reserved -> allocated); {@code CONFIRMED} es idempotente. */
    public void confirm(UUID reservationId) {
        reservations.confirm(reservationId);
    }

    /** True si la reserva esta {@code CONFIRMED} (guarda de despacho de WF-38). */
    public boolean isConfirmed(UUID reservationId) {
        return reservations.isConfirmed(reservationId);
    }

    /** Nodo donde se reservo la linea (destino de una reposicion por RMA). */
    public Optional<UUID> nodeOf(UUID reservationId) {
        return reservations.nodeOf(reservationId);
    }

    /** Despacho (WF-38): saca del almacen la cantidad asignada a una reserva {@code CONFIRMED}. */
    public void consume(UUID reservationId, int quantity, String referenceType, UUID referenceId, UUID actorId) {
        reservations.consume(reservationId, quantity, referenceType, referenceId, actorId);
    }

    /** Vence las reservas HELD caducadas del tenant en contexto; devuelve cuantas vencio. */
    public int expireDue(int limit) {
        return reservations.expireDue(limit);
    }
}
