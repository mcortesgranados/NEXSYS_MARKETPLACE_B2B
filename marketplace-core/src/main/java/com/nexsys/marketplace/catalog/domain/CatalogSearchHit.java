package com.nexsys.marketplace.catalog.domain;

import java.util.Map;
import java.util.UUID;

/**
 * Un SKU publicado y activo que devuelve la busqueda del catalogo (WF-11), con su producto, fabricante y
 * categoria, y los atributos normalizados del SKU por codigo ({@code ram_gb} -> {@code 16}).
 */
public record CatalogSearchHit(
        UUID skuId,
        String skuCode,
        String skuName,
        String uom,
        String licenseType,
        Integer termMonths,
        UUID productId,
        String productName,
        String productType,
        UUID catalogId,
        UUID manufacturerId,
        UUID categoryId,
        String categoryName,
        Map<String, String> attributes) {
}
