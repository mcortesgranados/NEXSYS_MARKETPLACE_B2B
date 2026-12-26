package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.ProductAttribute;

import java.util.UUID;

/** Vista HTTP de un atributo de catalogo (WF-09). */
public record ProductAttributeResponse(UUID id, UUID catalogId, String code, String name, String type, String unit,
                                       boolean filterable) {

    public static ProductAttributeResponse from(ProductAttribute attribute) {
        return new ProductAttributeResponse(attribute.getId(), attribute.getCatalogId(), attribute.getCode(),
                attribute.getName(), attribute.getType().name(), attribute.getUnit(), attribute.isFilterable());
    }
}
