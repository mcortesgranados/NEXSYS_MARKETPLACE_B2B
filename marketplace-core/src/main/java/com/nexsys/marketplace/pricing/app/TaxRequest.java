package com.nexsys.marketplace.pricing.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Calculo de impuesto de una linea (WF-18): base, moneda, pais ISO-2, tax_category y fecha opcional. */
public record TaxRequest(
        @NotNull @DecimalMin("0") BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotBlank @Size(min = 2, max = 2) String country,
        @NotBlank @Size(max = 32) String taxCategory,
        LocalDate onDate) {
}
