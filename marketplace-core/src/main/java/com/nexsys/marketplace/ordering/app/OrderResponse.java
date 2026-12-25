package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.SalesOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Representacion de lectura de una orden con sus lineas e historial de estados. */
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
) {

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
}
