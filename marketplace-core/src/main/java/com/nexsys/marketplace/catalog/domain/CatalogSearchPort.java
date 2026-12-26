package com.nexsys.marketplace.catalog.domain;

import java.util.Set;
import java.util.UUID;

/**
 * Puerto de la consulta de busqueda del catalogo (WF-11). El adaptador JDBC vive en {@code catalog.infra}
 * y consulta {@code sku}, {@code product}, {@code category}, {@code sku_attribute_value} y
 * {@code product_attribute} del tenant; solo considera SKU {@code ACTIVE} de productos {@code PUBLISHED}
 * de los fabricantes elegibles para el partner ({@code eligibleManufacturerIds}). Si el conjunto de
 * fabricantes elegibles esta vacio, no hay coincidencias ni facetas.
 */
public interface CatalogSearchPort {

    CatalogSearchResult search(CatalogSearchQuery query, Set<UUID> eligibleManufacturerIds);

    /** SKU publicados y activos de los fabricantes elegibles, sin aplicar los filtros de la consulta. */
    long countEligible(UUID tenantId, Set<UUID> eligibleManufacturerIds);
}
