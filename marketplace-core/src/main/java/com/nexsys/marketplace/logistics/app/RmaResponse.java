package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.Rma;
import com.nexsys.marketplace.shared.audit.AuditPayload;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Lectura de un RMA (WF-39) con su resolucion y la nota credito si la tiene. */
public record RmaResponse(
        UUID id,
        UUID orderId,
        UUID orderLineId,
        UUID skuId,
        UUID serialId,
        int quantity,
        String reason,
        String status,
        String resolution,
        UUID stockNodeId,
        UUID creditNoteId,
        BigDecimal creditAmount,
        Instant createdAt,
        Instant updatedAt
) implements AuditPayload {

    public static RmaResponse from(Rma rma) {
        return new RmaResponse(
                rma.getId(),
                rma.getOrderId(),
                rma.getOrderLineId(),
                rma.getSkuId(),
                rma.getSerialId(),
                rma.getQuantity(),
                rma.getReason(),
                rma.getStatus().name(),
                rma.getResolution() == null ? null : rma.getResolution().name(),
                rma.getStockNodeId(),
                rma.getCreditNoteId(),
                rma.getCreditAmount(),
                rma.getCreatedAt(),
                rma.getUpdatedAt()
        );
    }

    @Override
    public Map<String, Object> auditPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("orderId", orderId.toString());
        payload.put("orderLineId", orderLineId.toString());
        payload.put("quantity", quantity);
        payload.put("status", status);
        payload.put("resolution", resolution);
        return payload;
    }
}
