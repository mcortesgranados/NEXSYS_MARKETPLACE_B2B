package com.nexsys.marketplace.pricing.app;

/** Resultado de convertir un importe (WF-18): tasa congelada, fecha y monto destino en unidad menor. */
public record ConversionResponse(String baseCurrency, String quoteCurrency, String rate, String rateDate,
                                 String amount, String convertedAmount, int minorUnits) {
}
