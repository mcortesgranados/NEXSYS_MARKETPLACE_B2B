package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.domain.CartPrice;
import com.nexsys.marketplace.ordering.domain.CartPricingPort;
import com.nexsys.marketplace.pricing.api.PricingQuoteFacade;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/** Adaptador de {@link CartPricingPort} sobre {@code pricing.api.PricingQuoteFacade} (WF-22). */
@Component
public class CartPricingAdapter implements CartPricingPort {

    private final PricingQuoteFacade pricing;

    public CartPricingAdapter(PricingQuoteFacade pricing) {
        this.pricing = pricing;
    }

    @Override
    public CartPrice quote(UUID partnerId, UUID skuId, int quantity, Integer termMonths) {
        PricingQuoteFacade.PricingQuote quote = pricing.quote(partnerId, skuId, quantity, termMonths);
        BigDecimal unitPrice = quote.finalPrice().divide(BigDecimal.valueOf(quantity), 4, RoundingMode.HALF_UP);
        return new CartPrice(quote.priceCalculationId(), quote.currency(), unitPrice, quote.finalPrice(),
                quote.validUntil(), quote.requiresApproval());
    }
}
