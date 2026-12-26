package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Cambio del limite de credito y su moneda (WF-07); un limite negativo es {@code 422 INVALID_CREDIT_LIMIT}. */
public record ChangeCreditLimitRequest(
        @NotNull BigDecimal creditLimit,
        @NotBlank @Size(min = 3, max = 3) String creditCurrency) {
}

