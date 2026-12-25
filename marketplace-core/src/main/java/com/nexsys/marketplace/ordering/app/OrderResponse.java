package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.shared.audit.AuditPayload;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Representacion de lectura de una orden con sus lineas e historial de estados. El resumen que se sella
 * en la auditoria ({@link #auditPayload()}) permite reconstruir el estado sin abrir el resto del JSON.
 */
public record OrderResponse(
        UUID id,
        UUID partnerId,
        UUID endCustomerId,
        UUID quoteId,
        UUID quoteVersionId,
        UUID customerPoId,
        String status,
        String currency,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal total,
        String creditStatus,
        String idempotencyKey,
        long version,
        Instant createdAt,
        Instant updatedAt,
        List<OrderLineResponse> lines,
        List<OrderStatusHistoryResponse> history
) implements AuditPayload {

    public static OrderResponse from(SalesOrder order) {
        return new OrderResponse(
                order.getId(),
                order.getPartnerId(),
                order.getEndCustomerId(),
                order.getQuoteId(),
                order.getQuoteVersionId(),
                order.getCustomerPoId(),
                order.getStatus().name(),
                order.getCurrency(),
                order.getSubtotal(),
                order.getDiscountTotal(),
                order.getTaxTotal(),
                order.getTotal(),
                order.getCreditStatus().name(),
                order.getIdempotencyKey(),
                order.getVersion(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getLines().stream().map(OrderLineResponse::from).toList(),
                order.getHistory().stream().map(OrderStatusHistoryResponse::from).toList()
        );
    }

    /** Resumen que se sella en {@code after_json} / {@code after_hash} de la auditoria (WF-14). */
    @Override
    public Map<String, Object> auditPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("status", status);
        payload.put("partnerId", partnerId == null ? null : partnerId.toString());
        payload.put("currency", currency);
        payload.put("total", total == null ? null : total.toPlainString());
        payload.put("creditStatus", creditStatus);
        payload.put("version", version);
        return payload;
    }
}
