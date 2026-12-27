package com.nexsys.marketplace.ordering.domain;

import java.math.BigDecimal;
import java.util.List;

/** Totales de una version de cotizacion (WF-23): subtotal, descuento, impuesto y total en escala 4. */
public record QuoteTotals(BigDecimal subtotal, BigDecimal discountTotal, BigDecimal taxTotal, BigDecimal total) {

    /** Calcula los totales a partir de las lineas (subtotal = unit x qty; descuento = subtotal - total de linea). */
    public static QuoteTotals of(List<QuoteLine> lines) {
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (QuoteLine line : lines) {
            BigDecimal gross = line.getUnitPrice().multiply(BigDecimal.valueOf(line.getQuantity()));
            subtotal = subtotal.add(gross);
            discount = discount.add(gross.subtract(line.getTotal()));
            tax = tax.add(line.getTaxAmount());
            total = total.add(line.getTotal());
        }
        return new QuoteTotals(subtotal, discount, tax, total);
    }
}
