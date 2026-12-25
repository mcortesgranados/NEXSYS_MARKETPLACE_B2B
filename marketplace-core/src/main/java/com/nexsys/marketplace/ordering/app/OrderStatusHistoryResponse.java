package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.OrderStatusHistory;

import java.time.Instant;
import java.util.UUID;

/** Representacion de lectura de una transicion registrada en el historial de la orden. */
public record OrderStatusHistoryResponse(
        String fromStatus,
        String toStatus,
        String reason,
        UUID actorId,
        Instant occurredAt
) {

    public static OrderStatusHistoryResponse from(OrderStatusHistory entry) {
        return new OrderStatusHistoryResponse(
                entry.getFromStatus() == null ? null : entry.getFromStatus().name(),
                entry.getToStatus().name(),
                entry.getReason(),
                entry.getActorId(),
                entry.getOccurredAt()
        );
    }
}
