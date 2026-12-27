package com.nexsys.marketplace.pricing.domain;

import java.time.LocalDate;

/** Fila de {@code currency_config} (WF-18): unidades menores de una moneda y su vigencia. */
public record CurrencyConfigRow(String currency, int minorUnits, LocalDate validFrom, LocalDate validTo) {

    public boolean isEffectiveAt(LocalDate onDate) {
        return !onDate.isBefore(validFrom) && (validTo == null || !onDate.isAfter(validTo));
    }
}
