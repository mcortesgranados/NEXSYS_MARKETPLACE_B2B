package com.nexsys.marketplace.pricing.app;

/** Resultado del impuesto de una linea (WF-18): tasa vigente, base, impuesto y total redondeados. */
public record TaxResponse(String country, String taxCategory, String ratePercent, String baseAmount,
                          String taxAmount, String totalAmount, int minorUnits, boolean exempt) {
}
