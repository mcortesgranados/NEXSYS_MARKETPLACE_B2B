package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;

import java.util.Objects;
import java.util.UUID;

/** Entradas de un calculo de precio (WF-15): tenant, partner, SKU, cantidad y plazo opcional. */
public record PricingInputs(UUID tenantId, UUID partnerId, UUID skuId, int quantity, Integer termMonths) {

    public PricingInputs {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(partnerId, "partnerId");
        Objects.requireNonNull(skuId, "skuId");
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "quantity debe ser mayor que cero");
        }
        if (termMonths != null && termMonths <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "termMonths debe ser positivo");
        }
    }
}
