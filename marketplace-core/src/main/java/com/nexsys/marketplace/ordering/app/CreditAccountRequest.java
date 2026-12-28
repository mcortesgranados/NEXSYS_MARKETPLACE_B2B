package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

/** Alta de linea de credito o cambio de limite del partner (WF-27). */
public record CreditAccountRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
        @NotNull @DecimalMin("0") BigDecimal limitAmount
) {
}
