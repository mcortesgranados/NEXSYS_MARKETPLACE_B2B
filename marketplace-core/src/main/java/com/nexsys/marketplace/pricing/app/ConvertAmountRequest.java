package com.nexsys.marketplace.pricing.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Conversion de moneda (WF-18): importe, moneda origen y destino ISO 4217 y fecha opcional (hoy por defecto). */
public record ConvertAmountRequest(
        @NotNull @DecimalMin("0") BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String baseCurrency,
        @NotBlank @Size(min = 3, max = 3) String quoteCurrency,
        LocalDate onDate) {
}
