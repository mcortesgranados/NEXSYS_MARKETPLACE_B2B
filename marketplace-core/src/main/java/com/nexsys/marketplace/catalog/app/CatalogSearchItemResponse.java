package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.CatalogSearchHit;

import java.util.Map;
import java.util.UUID;

/** Un SKU elegible de la busqueda de catalogo (WF-11) con su producto, categoria y atributos normalizados. */
public record CatalogSearchItemResponse(
        UUID skuId,
        String skuCode,
        String name,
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

    public static CatalogSearchItemResponse from(CatalogSearchHit hit) {
        return new CatalogSearchItemResponse(hit.skuId(), hit.skuCode(), hit.skuName(), hit.uom(),
                hit.licenseType(), hit.termMonths(), hit.productId(), hit.productName(), hit.productType(),
                hit.catalogId(), hit.manufacturerId(), hit.categoryId(), hit.categoryName(), hit.attributes());
    }
}
