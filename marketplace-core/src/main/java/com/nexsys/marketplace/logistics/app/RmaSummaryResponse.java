package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.Rma;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Fila del listado de RMAs (WF-39). */
public record RmaSummaryResponse(
        UUID id,
        UUID orderId,
        UUID orderLineId,
        int quantity,
        String reason,
        String status,
        String resolution,
        BigDecimal creditAmount,
        Instant createdAt
) {

    public static RmaSummaryResponse from(Rma rma) {
        return new RmaSummaryResponse(rma.getId(), rma.getOrderId(), rma.getOrderLineId(), rma.getQuantity(),
                rma.getReason(), rma.getStatus().name(),
                rma.getResolution() == null ? null : rma.getResolution().name(), rma.getCreditAmount(),
                rma.getCreatedAt());
    }
}
