package com.nexsys.marketplace.subscriptions.api;

import com.nexsys.marketplace.pricing.api.PricingQuoteFacade;
import com.nexsys.marketplace.subscriptions.domain.RenewalPricingPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Adaptador de cotizacion para renovaciones (WF-36): usa la fachada publica de Pricing. */
@Component
public class RenewalPricingAdapter implements RenewalPricingPort {

    private final PricingQuoteFacade pricing;

    public RenewalPricingAdapter(PricingQuoteFacade pricing) {
        this.pricing = pricing;
    }

    @Override
    public Quote quote(UUID partnerId, UUID skuId, int quantity, Integer termMonths) {
        PricingQuoteFacade.PricingQuote quote = pricing.quote(partnerId, skuId, quantity, termMonths);
        return new Quote(quote.priceCalculationId(), quote.currency(), quote.finalPrice());
    }
}
