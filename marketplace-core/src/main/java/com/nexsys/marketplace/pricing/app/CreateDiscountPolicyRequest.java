package com.nexsys.marketplace.pricing.app;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/** Politica de descuento (WF-17): tope y umbral de aprobacion, acotados por rol, partner y/o fabricante. */
public record CreateDiscountPolicyRequest(
        String role,
        UUID partnerId,
        UUID manufacturerId,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal maxDiscountPercent,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal approvalThresholdPercent) {
}
