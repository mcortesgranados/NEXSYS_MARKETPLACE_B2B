package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.InvoiceLine;

import java.math.BigDecimal;
import java.util.UUID;

public record InvoiceLineResponse(
        UUID id,
        int lineNo,
        UUID orderLineId,
        String description,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal netAmount,
        BigDecimal taxRate,
        BigDecimal taxAmount,
        BigDecimal roundingAdjustment,
        BigDecimal total
) {

    public static InvoiceLineResponse from(InvoiceLine line) {
        return new InvoiceLineResponse(
                line.getId(),
                line.getLineNo(),
                line.getOrderLineId(),
                line.getDescription(),
                line.getQuantity(),
                line.getUnitPrice(),
                line.getNetAmount(),
                line.getTaxRate(),
                line.getTaxAmount(),
                line.getRoundingAdjustment(),
                line.getTotal()
        );
    }
}
