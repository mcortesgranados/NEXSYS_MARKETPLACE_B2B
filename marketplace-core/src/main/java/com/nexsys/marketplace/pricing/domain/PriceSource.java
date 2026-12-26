package com.nexsys.marketplace.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Precio de lista resuelto para un calculo (WF-15): la lista vigente, su version y el item que aplica por
 * SKU, cantidad minima, termino y base de precio. Lo produce {@code PriceSourcePort} (SQL en
 * {@code pricing.infra}) con la precedencia de 05 §4.2 paso 1: lista de contrato vigente del partner y
 * fabricante -> lista por tier -> lista publica.
 */
public record PriceSource(
        UUID priceListId,
        String priceListName,
        long priceListVersion,
        String currency,
        LocalDate validTo,
        UUID itemId,
        BigDecimal listPrice,
        PriceBasis basis,
        int minimumQuantity,
        Integer itemTermMonths) {
}
