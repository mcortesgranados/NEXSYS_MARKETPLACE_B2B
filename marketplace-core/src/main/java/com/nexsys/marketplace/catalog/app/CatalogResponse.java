package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.Catalog;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de un catalogo (WF-09). */
public record CatalogResponse(UUID id, String name, String status, String defaultCurrency, String defaultLocale,
                              Instant createdAt) {

    public static CatalogResponse from(Catalog catalog) {
        return new CatalogResponse(catalog.getId(), catalog.getName(), catalog.getStatus().name(),
                catalog.getDefaultCurrency(), catalog.getDefaultLocale(), catalog.getCreatedAt());
    }
}
