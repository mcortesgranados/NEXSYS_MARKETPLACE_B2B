package com.nexsys.marketplace.logistics.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de inventario para logistica (WF-38/WF-39): confirmar la reserva al preparar, verificar que
 * esta {@code CONFIRMED} antes de despachar, consumir el stock asignado al despachar y reponer stock
 * con un movimiento {@code RETURN} cuando un RMA se recibe con reposicion. Lo implementa
 * {@code logistics.api.InventoryLogisticsAdapter} sobre las fachadas de {@code inventory.api}.
 */
public interface InventoryLogisticsPort {

    /** {@code HELD -> CONFIRMED} (reserved -> allocated). Si no es confirmable responde 409. */
    void confirmReservation(UUID reservationId);

    boolean isReservationConfirmed(UUID reservationId);

    /** Nodo donde se reservo la linea (destino de la reposicion). */
    Optional<UUID> reservationNodeId(UUID reservationId);

    /** Despacho: baja {@code on_hand} y {@code allocated} y deja el movimiento {@code OUT}. */
    void consumeReservation(UUID reservationId, int quantity, String referenceType, UUID referenceId, UUID actorId);

    /** Reposicion por RMA: suma al inventario y deja el movimiento {@code RETURN}. */
    void returnStock(UUID nodeId, UUID skuId, int quantity, String reason, String referenceType, UUID referenceId,
                     UUID actorId);
}
