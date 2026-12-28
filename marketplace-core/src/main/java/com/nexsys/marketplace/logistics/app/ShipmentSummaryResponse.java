package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.Shipment;

import java.time.Instant;
import java.util.UUID;

/** Fila del listado de envios (WF-38). */
public record ShipmentSummaryResponse(
        UUID id,
        UUID orderId,
        String carrier,
        String trackingNumber,
        String status,
        int lineCount,
        Instant shippedAt,
        Instant deliveredAt,
        Instant createdAt
) {

    public static ShipmentSummaryResponse from(Shipment shipment) {
        return new ShipmentSummaryResponse(shipment.getId(), shipment.getOrderId(), shipment.getCarrier(),
                shipment.getTrackingNumber(), shipment.getStatus().name(), shipment.getLines().size(),
                shipment.getShippedAt(), shipment.getDeliveredAt(), shipment.getCreatedAt());
    }
}
