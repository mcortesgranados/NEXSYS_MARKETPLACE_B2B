package com.nexsys.marketplace.catalog.app;

import java.util.UUID;

/** Valor normalizado de un atributo del SKU (WF-10). */
public record SkuAttributeValueResponse(UUID attributeId, String code, String value, String normalizedValue) {
}
