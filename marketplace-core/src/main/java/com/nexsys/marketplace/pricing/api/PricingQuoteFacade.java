package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.PriceCalculationRequest;
import com.nexsys.marketplace.pricing.app.PriceCalculationResponse;
import com.nexsys.marketplace.pricing.app.PriceCalculationService;
import com.nexsys.marketplace.shared.api.ActorId;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Fachada publica de Pricing para otros contextos (PKG-02): pide un PriceCalculation nuevo con la misma
 * logica del API (PriceCalculationService.calculate) y devuelve una foto minima para el carrito (WF-22).
 */
@Component
public class PricingQuoteFacade {

    public record PricingQuote(UUID priceCalculationId, String currency, BigDecimal basePrice,
                               BigDecimal discountTotal, BigDecimal finalPrice, Instant validUntil,
                               boolean requiresApproval) {
    }

    private final PriceCalculationService calculations;

    public PricingQuoteFacade(PriceCalculationService calculations) {
        this.calculations = calculations;
    }

    public PricingQuote quote(UUID partnerId, UUID skuId, int quantity, Integer termMonths) {
        PriceCalculationResponse response = calculations.calculate(
                new PriceCalculationRequest(partnerId, skuId, quantity, termMonths), ActorId.current());
        return new PricingQuote(response.id(), response.currency(),
                new BigDecimal(response.basePrice()), new BigDecimal(response.discountTotal()),
                new BigDecimal(response.finalPrice()), Instant.parse(response.validUntil()),
                Boolean.TRUE.equals(response.requiresApproval()));
    }
}
