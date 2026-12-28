package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.ProofOfDelivery;
import com.nexsys.marketplace.logistics.domain.Shipment;
import com.nexsys.marketplace.logistics.domain.ShipmentLine;
import com.nexsys.marketplace.logistics.domain.TrackingEvent;
import com.nexsys.marketplace.shared.audit.AuditPayload;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Lectura completa de un envio (WF-38): lineas con serial, tracking y POD. */
public record ShipmentResponse(
        UUID id,
        UUID orderId,
        String carrier,
        String trackingNumber,
        String status,
        Instant shippedAt,
        Instant deliveredAt,
        Instant createdAt,
        Instant updatedAt,
        List<Line> lines,
        List<Tracking> tracking,
        ProofOfDeliveryView proofOfDelivery
) implements AuditPayload {

    public static ShipmentResponse from(Shipment shipment) {
        ProofOfDelivery pod = shipment.getProofOfDelivery();
        return new ShipmentResponse(
                shipment.getId(),
                shipment.getOrderId(),
                shipment.getCarrier(),
                shipment.getTrackingNumber(),
                shipment.getStatus().name(),
                shipment.getShippedAt(),
                shipment.getDeliveredAt(),
                shipment.getCreatedAt(),
                shipment.getUpdatedAt(),
                shipment.getLines().stream().map(Line::from).toList(),
                shipment.getTracking().stream().map(Tracking::from).toList(),
                pod == null ? null : new ProofOfDeliveryView(pod.getId(), pod.getReceivedBy(),
                        pod.getDocumentUrl(), pod.getDeliveredAt())
        );
    }

    @Override
    public Map<String, Object> auditPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("orderId", orderId.toString());
        payload.put("status", status);
        payload.put("carrier", carrier);
        payload.put("trackingNumber", trackingNumber);
        payload.put("lineCount", lines.size());
        return payload;
    }

    public record Line(UUID id, int lineNo, UUID orderLineId, int quantity, UUID serialId) {

        static Line from(ShipmentLine line) {
            return new Line(line.getId(), line.getLineNo(), line.getOrderLineId(), line.getQuantity(),
                    line.getSerialId());
        }
    }

    public record Tracking(UUID id, String code, String description, Instant occurredAt, String source) {

        static Tracking from(TrackingEvent event) {
            return new Tracking(event.getId(), event.getCode(), event.getDescription(), event.getOccurredAt(),
                    event.getSource());
        }
    }

    public record ProofOfDeliveryView(UUID id, String receivedBy, String documentUrl, Instant deliveredAt) {
    }
}
