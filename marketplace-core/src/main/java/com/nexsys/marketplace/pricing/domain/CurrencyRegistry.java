package com.nexsys.marketplace.pricing.domain;

import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

/**
 * Registro de monedas (WF-18, 05 §4.1): unidades menores (escala) de una moneda en una fecha. Usa la
 * fila vigente de {@code currency_config} y, si la moneda no esta configurada, las unidades menores ISO
 * 4217 de {@link Currency} (0 para JPY, 2 para COP/USD/EUR); una moneda desconocida es {@code 400}.
 */
public final class CurrencyRegistry {

    private final List<CurrencyConfigRow> rows;

    public CurrencyRegistry(List<CurrencyConfigRow> rows) {
        this.rows = rows == null ? List.of() : List.copyOf(rows);
    }

    public static CurrencyRegistry empty() {
        return new CurrencyRegistry(List.of());
    }

    /** Unidades menores de {@code currency} vigentes en {@code onDate}. */
    public int minorUnits(String currencyCode, LocalDate onDate) {
        String code = normalize(currencyCode);
        for (CurrencyConfigRow row : rows) {
            if (row.currency().equalsIgnoreCase(code) && row.isEffectiveAt(onDate)) {
                return row.minorUnits();
            }
        }
        return Math.max(Currency.getInstance(code).getDefaultFractionDigits(), 0);
    }

    private static String normalize(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            throw new IllegalArgumentException("Moneda obligatoria");
        }
        String code = currencyCode.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(code);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Moneda ISO 4217 desconocida: " + currencyCode);
        }
        return code;
    }
}
