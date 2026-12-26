package com.nexsys.marketplace.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Resultado determinista de un calculo de precio antes de persistirlo como {@link PriceCalculation}. */
public record PricingResult(
        UUID priceListId,
        String priceListName,
        long priceListVersion,
        String currency,
        BigDecimal basePrice,
        BigDecimal discountTotal,
        BigDecimal finalPrice,
        String inputsHash,
        Instant validUntil,
        boolean floorApplied,
        List<PricingStep> steps,
        BigDecimal requestedDiscountTotal,
        boolean requiresApproval,
        BigDecimal effectiveCapPercent,
        boolean discountCapApplied) {

    public PricingResult {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}
