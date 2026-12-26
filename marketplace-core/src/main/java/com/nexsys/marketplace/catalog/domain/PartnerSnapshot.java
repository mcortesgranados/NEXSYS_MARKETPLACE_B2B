package com.nexsys.marketplace.catalog.domain;

import java.util.UUID;

/**
 * Ficha minima del partner que necesita la elegibilidad de catalogo (WF-11): estado, territorio y
 * segmento. La lee {@link PartnerEligibilityPort} en {@code catalog.infra} por SQL (la red comercial es
 * de otro contexto y no se depende de sus clases). {@code status} usa los valores de {@code partner.status}
 * ({@code ACTIVE}, {@code BLOCKED}, {@code INACTIVE}).
 */
public record PartnerSnapshot(UUID partnerId, String status, String territory, String segment) {

    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(status);
    }
}
