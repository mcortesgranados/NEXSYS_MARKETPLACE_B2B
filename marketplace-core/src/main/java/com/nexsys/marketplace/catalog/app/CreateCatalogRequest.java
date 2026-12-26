package com.nexsys.marketplace.catalog.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Alta de un catalogo (WF-09): nombre, moneda por defecto (ISO 4217) y locale opcional. */
public record CreateCatalogRequest(
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Size(min = 3, max = 3) String defaultCurrency,
        @Size(max = 16) String defaultLocale) {
}
