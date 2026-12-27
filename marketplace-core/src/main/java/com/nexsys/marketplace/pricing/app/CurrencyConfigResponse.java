package com.nexsys.marketplace.pricing.app;

/** Unidades menores vigentes de una moneda en una fecha (WF-18). */
public record CurrencyConfigResponse(String currency, int minorUnits, String onDate) {
}
