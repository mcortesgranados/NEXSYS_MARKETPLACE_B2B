package com.nexsys.marketplace.ordering.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Precio de una linea de carrito tal como lo devuelve Pricing (WF-22, puerto hacia pricing). */
public record CartPrice(UUID priceCalculationId, String currency, BigDecimal unitPrice, BigDecimal finalPrice,
                        Instant validUntil, boolean requiresApproval) {
}
