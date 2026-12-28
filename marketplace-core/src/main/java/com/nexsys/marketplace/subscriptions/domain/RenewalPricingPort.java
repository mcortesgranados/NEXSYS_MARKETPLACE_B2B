package com.nexsys.marketplace.subscriptions.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Puerto de cotizacion de la renovacion (WF-36): pide a Pricing el precio vigente del termino completo. */
public interface RenewalPricingPort {

    Quote quote(UUID partnerId, UUID skuId, int quantity, Integer termMonths);

    record Quote(UUID priceCalculationId, String currency, BigDecimal amount) {
    }
}
