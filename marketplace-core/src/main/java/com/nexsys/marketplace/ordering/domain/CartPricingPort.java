package com.nexsys.marketplace.ordering.domain;

import java.util.UUID;

/**
 * Puerto hacia Pricing (WF-22): pide un PriceCalculation nuevo (nunca reutiliza la logica de precios).
 * Lo implementa {@code ordering.api.CartPricingAdapter} llamando a {@code pricing.api.PricingQuoteFacade}.
 */
public interface CartPricingPort {

    CartPrice quote(UUID partnerId, UUID skuId, int quantity, Integer termMonths);
}
