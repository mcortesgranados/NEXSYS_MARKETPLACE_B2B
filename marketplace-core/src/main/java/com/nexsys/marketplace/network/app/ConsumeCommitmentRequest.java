package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Consumo de un compromiso (WF-08): solo suma; cantidad y monto no negativos. */
public record ConsumeCommitmentRequest(@Min(0) int quantity, @NotNull @DecimalMin("0.0") BigDecimal amount) {
}

