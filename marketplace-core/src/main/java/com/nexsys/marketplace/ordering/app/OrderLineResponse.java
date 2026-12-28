package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.SalesOrderLine;

import java.math.BigDecimal;
import java.util.UUID;

/** Representacion de lectura de una linea de orden. */
public record OrderLineResponse(
        UUID id,
        int lineNo,
        UUID skuId,
        int quantity,
        int deliveredQuantity,
        Integer termMonths,
        BigDecimal unitPrice,
        BigDecimal discountAmount,
        BigDecimal taxAmount,
        BigDecimal total,
        UUID reservationId,
        String status
) {

    public static OrderLineResponse from(SalesOrderLine line) {
        return new OrderLineResponse(
                line.getId(),
                line.getLineNo(),
                line.getSkuId(),
                line.getQuantity(),
                line.getDeliveredQuantity(),
                line.getTermMonths(),
                line.getUnitPrice(),
                line.getDiscountAmount(),
                line.getTaxAmount(),
                line.getTotal(),
                line.getReservationId(),
                line.getStatus().name()
        );
    }
}
