package com.nexsys.marketplace.pricing.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Solicitud de calculo de precio (WF-15): partner, SKU, cantidad y termino opcional en meses. */
public record PriceCalculationRequest(
        @NotNull UUID partnerId,
        @NotNull UUID skuId,
        @Min(1) int quantity,
        @Min(1) Integer termMonths) {
}
