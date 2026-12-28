package com.nexsys.marketplace.billing.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Linea calculada por {@code InvoiceCalculator}; {@code roundingAdjustment} puede ser negativa. */
public record InvoiceLineDraft(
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
}
