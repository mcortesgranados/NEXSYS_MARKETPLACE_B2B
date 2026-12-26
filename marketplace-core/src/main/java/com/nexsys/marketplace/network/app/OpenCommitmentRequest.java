package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Apertura de un compromiso por periodo (WF-08): minimo de cantidad y/o de monto. */
public record OpenCommitmentRequest(
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd,
        Integer minimumQuantity,
        BigDecimal minimumAmount,
        @NotBlank @Size(min = 3, max = 3) String currency) {
}

