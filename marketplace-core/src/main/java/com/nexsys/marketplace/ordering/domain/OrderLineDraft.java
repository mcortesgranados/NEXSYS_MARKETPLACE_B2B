package com.nexsys.marketplace.ordering.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Datos de una linea con los que se crea la orden. {@code discountAmount} y {@code taxAmount} son
 * opcionales ({@code null} equivale a cero); el agregado normaliza escala y signos.
 */
public record OrderLineDraft(
        UUID skuId,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal discountAmount,
        BigDecimal taxAmount,
        Integer termMonths
) {
}
