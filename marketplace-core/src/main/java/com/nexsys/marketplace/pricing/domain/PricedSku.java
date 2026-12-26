package com.nexsys.marketplace.pricing.domain;

import java.util.UUID;

/**
 * Datos minimos del SKU que necesita el calculo (WF-15): codigo, tipo de licencia y plazo del SKU. El SKU
 * debe existir en el tenant y estar {@code ACTIVE} en un producto {@code PUBLISHED} (se comprueba al
 * resolverlo en {@code pricing.infra}).
 */
public record PricedSku(UUID skuId, String skuCode, String licenseType, Integer termMonths) {

    public boolean isSubscription() {
        return "SUBSCRIPTION".equalsIgnoreCase(licenseType) || "TRIAL".equalsIgnoreCase(licenseType);
    }
}
