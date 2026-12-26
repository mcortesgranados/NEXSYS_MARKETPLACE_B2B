package com.nexsys.marketplace.pricing.domain;

/**
 * Un paso del desglose de 7 pasos de 05 §4.2. Los importes y tasas viajan como texto decimal
 * ({@code "1234.5600"}) para que el JSON no use numeros flotantes para dinero (05 §4.1).
 */
public record PricingStep(int step, String code, String label, String base, String rate, String result,
                          String detail) {
}
