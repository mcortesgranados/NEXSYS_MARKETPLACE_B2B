package com.nexsys.marketplace.pricing.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Alta de lista de precios en DRAFT (WF-16): fabricante, nombre, moneda, vigencia y opcionalmente
 * contrato (lista de contrato), tier de partner o marca de publica.
 */
public record CreatePriceListRequest(
        @NotNull UUID manufacturerId,
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull LocalDate validFrom,
        LocalDate validTo,
        UUID contractId,
        @Size(max = 32) String partnerTier,
        boolean isPublic) {
}
