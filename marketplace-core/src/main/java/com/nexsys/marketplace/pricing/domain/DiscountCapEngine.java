package com.nexsys.marketplace.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Paso 4 del calculo (WF-17, 05 §4.2): tope de descuento y umbral de aprobacion. Toma las politicas
 * activas que cubren al actor (sus roles), al partner y al fabricante; el tope efectivo es el minimo de
 * sus maximos y el umbral el minimo de sus umbrales. Si el descuento pedido por las reglas supera el
 * tope, se limita al tope ({@code capped}) y exige aprobacion; si no supera el tope pero alcanza el
 * umbral, se aplica tal cual y tambien exige aprobacion. Sin politica aplicable no hay tope distinto de
 * 100 % ni aprobacion.
 */
public final class DiscountCapEngine {

    public record CapDecision(boolean policyApplied, BigDecimal effectiveCapPercent, BigDecimal thresholdPercent,
                              BigDecimal requestedDiscountTotal, BigDecimal allowedDiscountTotal,
                              BigDecimal resultAfter, boolean capped, boolean requiresApproval) {
    }

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private DiscountCapEngine() {
    }

    public static CapDecision decide(BigDecimal basePrice, BigDecimal requestedDiscountTotal,
                                     List<DiscountPolicy> policies, Set<String> actorRoles, UUID partnerId,
                                     UUID manufacturerId) {
        BigDecimal base = basePrice.setScale(4, RoundingMode.HALF_UP);
        BigDecimal requested = requestedDiscountTotal == null ? BigDecimal.ZERO.setScale(4)
                : requestedDiscountTotal.setScale(4, RoundingMode.HALF_UP);
        BigDecimal requestedPercent = base.signum() <= 0 ? BigDecimal.ZERO.setScale(4)
                : requested.multiply(HUNDRED).divide(base, 4, RoundingMode.HALF_UP);
        BigDecimal cap = HUNDRED.setScale(4);
        BigDecimal threshold = null;
        if (policies != null) {
            for (DiscountPolicy policy : policies) {
                if (policy.covers(actorRoles, partnerId, manufacturerId)) {
                    if (policy.getMaxDiscountPercent().compareTo(cap) < 0) {
                        cap = policy.getMaxDiscountPercent();
                    }
                    if (threshold == null || policy.getApprovalThresholdPercent().compareTo(threshold) < 0) {
                        threshold = policy.getApprovalThresholdPercent();
                    }
                }
            }
        }
        if (threshold == null) {
            return new CapDecision(false, HUNDRED.setScale(4), null, requested, requested,
                    base.subtract(requested), false, false);
        }
        if (requestedPercent.compareTo(cap) > 0) {
            BigDecimal allowed = base.multiply(cap).divide(HUNDRED, 4, RoundingMode.HALF_UP);
            return new CapDecision(true, cap, threshold, requested, allowed, base.subtract(allowed), true, true);
        }
        boolean requiresApproval = requestedPercent.signum() > 0 && requestedPercent.compareTo(threshold) >= 0;
        return new CapDecision(true, cap, threshold, requested, requested, base.subtract(requested), false,
                requiresApproval);
    }
}
