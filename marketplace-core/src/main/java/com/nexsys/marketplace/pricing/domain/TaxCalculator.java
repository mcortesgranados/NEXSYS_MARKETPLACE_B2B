package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.Money;

import java.math.BigDecimal;

/**
 * Calculo de impuesto por linea (WF-18, 05 §4.5): la categoria {@code EXEMPT} es exenta (0 %) sin
 * consultar tasa; para el resto la tasa vigente la aporta {@code TaxRatePort} y el importe se redondea
 * HALF_UP a la unidad menor. El impuesto se calcula sobre la base imponible y se suma al total.
 */
public final class TaxCalculator {

    public static final String EXEMPT = "EXEMPT";

    private TaxCalculator() {
    }

    public static boolean isExempt(String taxCategory) {
        return taxCategory != null && EXEMPT.equalsIgnoreCase(taxCategory.trim());
    }

    public static Money tax(Money base, BigDecimal ratePercent, int minorUnits) {
        return RoundingPolicy.tax(base, ratePercent, minorUnits);
    }
}
