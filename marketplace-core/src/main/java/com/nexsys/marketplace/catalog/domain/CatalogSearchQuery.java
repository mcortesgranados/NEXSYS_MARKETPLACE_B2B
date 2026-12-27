package com.nexsys.marketplace.catalog.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Consulta de la busqueda de catalogo (WF-11): {@code tokens} (palabras normalizadas de {@code q} que
 * deben aparecer todas en {@code product.search_text}), {@code attributes} (codigo de atributo ->
 * valor normalizado, todos obligatorios: {@code ram_gb=16,storage_gb=512}), {@code categoryPath}
 * (path materializado de la categoria pedida; incluye el subarbol por prefijo), {@code manufacturerId}
 * y {@code skuId} opcionales (este ultimo para la ficha de SKU del portal, FE-02) y paginacion.
 */
public record CatalogSearchQuery(
        UUID tenantId,
        List<String> tokens,
        Map<String, String> attributes,
        String categoryPath,
        UUID manufacturerId,
        UUID skuId,
        int page,
        int size) {

    public CatalogSearchQuery {
        Objects.requireNonNull(tenantId, "tenantId");
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        attributes = attributes == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
        if (page < 0) {
            throw new IllegalArgumentException("page no puede ser negativo");
        }
        if (size < 1) {
            throw new IllegalArgumentException("size debe ser positivo");
        }
    }

    public int offset() {
        return page * size;
    }
}
